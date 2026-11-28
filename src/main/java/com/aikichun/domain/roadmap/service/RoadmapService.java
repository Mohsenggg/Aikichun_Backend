package com.aikichun.domain.roadmap.service;

import com.aikichun.common.exception.ResourceNotFoundException;
import com.aikichun.domain.check.dto.CheckDefinitionResponse;
import com.aikichun.domain.check.repository.CheckAssignmentRepository;
import com.aikichun.domain.progress.service.TraineeProgressService;
import com.aikichun.domain.roadmap.dto.PhaseResponse;
import com.aikichun.domain.roadmap.dto.RoadmapHierarchyResponse;
import com.aikichun.domain.roadmap.dto.RoadmapRequest;
import com.aikichun.domain.roadmap.dto.SubtaskResponse;
import com.aikichun.domain.roadmap.dto.TaskResponse;
import com.aikichun.domain.roadmap.dto.TraineeRoadmapHierarchyResponse;
import com.aikichun.domain.roadmap.entity.AccessMode;
import com.aikichun.domain.roadmap.entity.Phase;
import com.aikichun.domain.roadmap.entity.Roadmap;
import com.aikichun.domain.roadmap.entity.Subtask;
import com.aikichun.domain.roadmap.entity.Task;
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

        List<Phase> phases = phaseRepository.findAllPhasesWithTasksInRoadmap(roadmap.getId());
        if (!phases.isEmpty()) {
            taskRepository.findAllTasksWithSubtasksInRoadmap(roadmap.getId());
        }

        List<Long> leafTaskIds = new ArrayList<>();
        List<Long> subtaskIds = new ArrayList<>();

        for (Phase phase : phases) {
            if (phase.getTasks() == null)
                continue;
            for (Task task : phase.getTasks()) {
                if (task == null)
                    continue;
                if (!includeInactive && !task.isActive())
                    continue;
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

        List<PhaseResponse> phaseResponses = new ArrayList<>();
        for (Phase phase : phases) {
            List<Task> orderedTasks = phase.getTasks() == null ? Collections.emptyList()
                    : phase.getTasks().stream()
                            .filter(Objects::nonNull)
                            .filter(t -> includeInactive || t.isActive())
                            .sorted(Comparator.comparingInt(Task::getPosition))
                            .toList();

            List<TaskResponse> taskResponses = new ArrayList<>();
            for (Task task : orderedTasks) {
                List<Subtask> allSubtasks = task.getSubtasks() == null ? Collections.emptyList() : task.getSubtasks();
                boolean isContainer = !allSubtasks.isEmpty();

                List<SubtaskResponse> subtaskResponses = allSubtasks.stream()
                        .filter(Objects::nonNull)
                        .filter(s -> includeInactive || s.isActive())
                        .sorted(Comparator.comparingInt(Subtask::getPosition))
                        .map(s -> SubtaskResponse.fromEntity(s,
                                subtaskChecksMap.getOrDefault(s.getId(), Collections.emptyList())))
                        .toList();

                List<CheckDefinitionResponse> taskChecks = isContainer
                        ? Collections.emptyList()
                        : taskChecksMap.getOrDefault(task.getId(), Collections.emptyList());

                taskResponses.add(TaskResponse.fromEntity(task, isContainer, taskChecks, subtaskResponses));
            }

            phaseResponses.add(PhaseResponse.fromEntity(phase, taskResponses));
        }

        return RoadmapHierarchyResponse.builder()
                .id(roadmap.getId())
                .name(roadmap.getName())
                .description(roadmap.getDescription())
                .isActive(roadmap.isActive())
                .accessMode(roadmap.getAccessMode() != null ? roadmap.getAccessMode() : AccessMode.OPEN)
                .phases(phaseResponses)
                .createdAt(roadmap.getCreatedAt())
                .updatedAt(roadmap.getUpdatedAt())
                .build();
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
}
