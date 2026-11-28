package com.aikichun.domain.roadmap.service;

import com.aikichun.common.exception.ResourceNotFoundException;
import com.aikichun.domain.check.dto.CheckDefinitionResponse;
import com.aikichun.domain.check.repository.CheckAssignmentRepository;
import com.aikichun.domain.progress.service.TraineeProgressService;
import com.aikichun.domain.roadmap.dto.LevelResponse;
import com.aikichun.domain.roadmap.dto.PhaseResponse;
import com.aikichun.domain.roadmap.dto.RoadmapHierarchyResponse;
import com.aikichun.domain.roadmap.dto.RoadmapRequest;
import com.aikichun.domain.roadmap.dto.SubtaskResponse;
import com.aikichun.domain.roadmap.dto.TaskResponse;
import com.aikichun.domain.roadmap.dto.TraineeRoadmapHierarchyResponse;
import com.aikichun.domain.roadmap.entity.AccessMode;
import com.aikichun.domain.roadmap.entity.Level;
import com.aikichun.domain.roadmap.entity.Phase;
import com.aikichun.domain.roadmap.entity.Roadmap;
import com.aikichun.domain.roadmap.entity.Subtask;
import com.aikichun.domain.roadmap.entity.Task;
import com.aikichun.domain.roadmap.repository.LevelRepository;
import com.aikichun.domain.roadmap.repository.PhaseRepository;
import com.aikichun.domain.roadmap.repository.RoadmapRepository;
import com.aikichun.domain.roadmap.repository.TaskRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class RoadmapService {

    private final RoadmapRepository roadmapRepository;
    private final LevelRepository levelRepository;
    private final PhaseRepository phaseRepository;
    private final TaskRepository taskRepository;
    private final CheckAssignmentRepository checkAssignmentRepository;
    private final TraineeProgressService traineeProgressService;

    @Transactional
    public Roadmap getOrCreateActiveRoadmap() {
        return roadmapRepository.findFirstByIsActiveTrue()
                .orElseGet(() -> {
                    Roadmap defaultRoadmap = Roadmap.builder()
                            .name("Default Learning Roadmap")
                            .description("Core dynamic learning curriculum")
                            .isActive(true)
                            .accessMode(AccessMode.OPEN)
                            .build();
                    return roadmapRepository.save(defaultRoadmap);
                });
    }

    @Transactional
    public RoadmapHierarchyResponse getCoachRoadmapHierarchy(boolean includeInactive) {
        Roadmap roadmap = getOrCreateActiveRoadmap();

        List<Level> levels = levelRepository.findAllLevelsWithPhasesInRoadmap(roadmap.getId());
        List<Phase> allPhases = Collections.emptyList();
        if (!levels.isEmpty()) {
            allPhases = phaseRepository.findAllPhasesWithTasksInRoadmap(roadmap.getId());
            if (!allPhases.isEmpty()) {
                taskRepository.findAllTasksWithSubtasksInRoadmap(roadmap.getId());
            }
        }

        CheckMaps checkMaps = loadCheckMapsForPhases(allPhases, includeInactive);
        Map<Long, List<Phase>> phasesByLevelId = allPhases.stream()
                .collect(Collectors.groupingBy(p -> p.getLevel().getId()));

        List<LevelResponse> levelResponses = levels.stream()
                .sorted(Comparator.comparingInt(Level::getPosition))
                .map(level -> buildLevelResponse(
                        level,
                        phasesByLevelId.getOrDefault(level.getId(), Collections.emptyList()),
                        includeInactive,
                        checkMaps))
                .toList();

        return RoadmapHierarchyResponse.builder()
                .id(roadmap.getId())
                .name(roadmap.getName())
                .description(roadmap.getDescription())
                .isActive(roadmap.isActive())
                .accessMode(roadmap.getAccessMode() != null ? roadmap.getAccessMode() : AccessMode.OPEN)
                .levels(levelResponses)
                .createdAt(roadmap.getCreatedAt())
                .updatedAt(roadmap.getUpdatedAt())
                .build();
    }

    @Transactional(readOnly = true)
    public LevelResponse getCoachLevelHierarchy(Long levelId, boolean includeInactive) {
        Level level = levelRepository.findByIdWithPhases(levelId)
                .orElseThrow(() -> new ResourceNotFoundException("Level not found with ID: " + levelId));

        List<Phase> phases = phaseRepository.findAllPhasesWithTasksInLevel(levelId);
        if (!phases.isEmpty()) {
            taskRepository.findAllTasksWithSubtasksInLevel(levelId);
        }

        CheckMaps checkMaps = loadCheckMapsForPhases(phases, includeInactive);
        return buildLevelResponse(level, phases, includeInactive, checkMaps);
    }

    @Transactional
    public TraineeRoadmapHierarchyResponse getTraineeRoadmapHierarchy(UUID traineeId) {
        Roadmap roadmap = getOrCreateActiveRoadmap();
        return traineeProgressService.buildTraineeHierarchy(traineeId, roadmap);
    }

    @Transactional
    public RoadmapHierarchyResponse updateRoadmap(Long id, RoadmapRequest request) {
        Roadmap roadmap = roadmapRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Roadmap not found with ID: " + id));

        roadmap.setName(request.getName().trim());
        if (request.getDescription() != null) {
            roadmap.setDescription(request.getDescription());
        }
        if (request.getIsActive() != null) {
            roadmap.setActive(request.getIsActive());
        }
        if (request.getAccessMode() != null) {
            roadmap.setAccessMode(request.getAccessMode());
        }

        roadmapRepository.save(roadmap);
        return getCoachRoadmapHierarchy(true);
    }

    private CheckMaps loadCheckMapsForPhases(List<Phase> phases, boolean includeInactive) {
        List<Long> leafTaskIds = new ArrayList<>();
        List<Long> subtaskIds = new ArrayList<>();

        for (Phase phase : phases) {
            if (phase.getTasks() == null) continue;
            for (Task task : phase.getTasks()) {
                if (task == null) continue;
                if (!includeInactive && !task.isActive()) continue;
                List<Subtask> subtasks = task.getSubtasks();
                if (subtasks == null || subtasks.isEmpty()) {
                    leafTaskIds.add(task.getId());
                } else {
                    for (Subtask subtask : subtasks) {
                        if (subtask != null && (includeInactive || subtask.isActive())) {
                            subtaskIds.add(subtask.getId());
                        }
                    }
                }
            }
        }

        Map<Long, List<CheckDefinitionResponse>> taskChecksMap = leafTaskIds.isEmpty()
                ? Collections.emptyMap()
                : checkAssignmentRepository.findByTaskIdInWithDefinition(leafTaskIds).stream()
                        .collect(Collectors.groupingBy(
                                a -> a.getTask().getId(),
                                Collectors.mapping(
                                        a -> CheckDefinitionResponse.fromEntity(a.getCheckDefinition()),
                                        Collectors.toList())));

        Map<Long, List<CheckDefinitionResponse>> subtaskChecksMap = subtaskIds.isEmpty()
                ? Collections.emptyMap()
                : checkAssignmentRepository.findBySubtaskIdInWithDefinition(subtaskIds).stream()
                        .collect(Collectors.groupingBy(
                                a -> a.getSubtask().getId(),
                                Collectors.mapping(
                                        a -> CheckDefinitionResponse.fromEntity(a.getCheckDefinition()),
                                        Collectors.toList())));

        return new CheckMaps(taskChecksMap, subtaskChecksMap);
    }

    private LevelResponse buildLevelResponse(
            Level level,
            List<Phase> phases,
            boolean includeInactive,
            CheckMaps checkMaps) {

        List<Phase> orderedPhases = phases == null ? Collections.emptyList()
                : phases.stream()
                        .filter(Objects::nonNull)
                        .sorted(Comparator.comparingInt(Phase::getPosition))
                        .toList();

        List<PhaseResponse> phaseResponses = new ArrayList<>();
        int totalTasksInLevel = 0;

        for (Phase phase : orderedPhases) {
            List<Task> orderedTasks = phase.getTasks() == null ? Collections.emptyList()
                    : phase.getTasks().stream()
                            .filter(Objects::nonNull)
                            .filter(t -> includeInactive || t.isActive())
                            .sorted(Comparator.comparingInt(Task::getPosition))
                            .toList();

            List<TaskResponse> taskResponses = new ArrayList<>();
            for (Task task : orderedTasks) {
                List<Subtask> allSubtasks = task.getSubtasks() == null ? Collections.emptyList() : task.getSubtasks();
                boolean hasSubtasks = !allSubtasks.isEmpty();

                List<SubtaskResponse> subtaskResponses = allSubtasks.stream()
                        .filter(Objects::nonNull)
                        .filter(s -> includeInactive || s.isActive())
                        .sorted(Comparator.comparingInt(Subtask::getPosition))
                        .map(s -> SubtaskResponse.fromEntity(s,
                                checkMaps.subtaskChecks().getOrDefault(s.getId(), Collections.emptyList())))
                        .toList();

                List<CheckDefinitionResponse> taskChecks = hasSubtasks
                        ? Collections.emptyList()
                        : checkMaps.taskChecks().getOrDefault(task.getId(), Collections.emptyList());

                taskResponses.add(TaskResponse.fromEntity(task, hasSubtasks, taskChecks, subtaskResponses));
            }

            totalTasksInLevel += taskResponses.size();
            phaseResponses.add(PhaseResponse.fromEntity(phase, taskResponses));
        }

        return LevelResponse.fromEntity(level, phaseResponses, phaseResponses.size(), totalTasksInLevel);
    }

    private record CheckMaps(
            Map<Long, List<CheckDefinitionResponse>> taskChecks,
            Map<Long, List<CheckDefinitionResponse>> subtaskChecks) {
    }
}
