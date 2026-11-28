package com.aikichun.domain.progress.service;

import com.aikichun.common.exception.BusinessRuleException;
import com.aikichun.common.exception.ResourceNotFoundException;
import com.aikichun.domain.check.entity.CheckAssignment;
import com.aikichun.domain.check.entity.CheckDefinition;
import com.aikichun.domain.check.repository.CheckAssignmentRepository;
import com.aikichun.domain.check.repository.CheckDefinitionRepository;
import com.aikichun.domain.progress.dto.CompetencyUpdateRequest;
import com.aikichun.domain.progress.dto.TraineeItemProgressResponse;
import com.aikichun.domain.progress.dto.TraineeRoadmapProgressResponse;
import com.aikichun.domain.progress.engine.DynamicProgressEngine;
import com.aikichun.domain.progress.engine.RoadmapProgressCalculator;
import com.aikichun.domain.progress.entity.TaskProgressStatus;
import com.aikichun.domain.progress.entity.TraineeCheckProgress;
import com.aikichun.domain.progress.entity.TraineeTaskProgress;
import com.aikichun.domain.progress.repository.TraineeCheckProgressRepository;
import com.aikichun.domain.progress.repository.TraineeTaskProgressRepository;
import com.aikichun.domain.roadmap.dto.TraineePhaseResponse;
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
import com.aikichun.domain.roadmap.repository.SubtaskRepository;
import com.aikichun.domain.roadmap.repository.TaskRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TraineeProgressService {

    private final TraineeTaskProgressRepository legacyProgressRepository;
    private final TraineeCheckProgressRepository traineeCheckProgressRepository;
    private final CheckAssignmentRepository checkAssignmentRepository;
    private final CheckDefinitionRepository checkDefinitionRepository;
    private final RoadmapRepository roadmapRepository;
    private final LevelRepository levelRepository;
    private final PhaseRepository phaseRepository;
    private final TaskRepository taskRepository;
    private final SubtaskRepository subtaskRepository;

    @Transactional
    public TraineeItemProgressResponse toggleTaskCheckProgress(
            UUID traineeId,
            Long taskId,
            Long checkDefinitionId,
            boolean completed,
            boolean isAdmin) {
        Task task = taskRepository.findById(taskId)
                .orElseThrow(() -> new ResourceNotFoundException("Task not found with ID: " + taskId));

        if (!task.isActive()) {
            throw new BusinessRuleException("Cannot update progress on an inactive Task.");
        }
        if (subtaskRepository.existsByTaskId(taskId)) {
            throw new BusinessRuleException(
                    "Checks cannot be toggled directly on a Task that has subtasks; toggle checks on its subtasks instead.");
        }
        if (!checkAssignmentRepository.existsByTaskIdAndCheckDefinitionId(taskId, checkDefinitionId)) {
            throw new BusinessRuleException("Check Definition " + checkDefinitionId + " is not assigned to Task " + taskId + ".");
        }

        assertPhaseUnlockedIfProgressive(traineeId, task.getPhase(), isAdmin);

        CheckDefinition checkDefinition = checkDefinitionRepository.findById(checkDefinitionId)
                .orElseThrow(() -> new ResourceNotFoundException("Check Definition not found with ID: " + checkDefinitionId));

        TraineeCheckProgress checkProgress = traineeCheckProgressRepository
                .findByTraineeIdAndTaskIdAndCheckDefinitionId(traineeId, taskId, checkDefinitionId)
                .orElseGet(() -> TraineeCheckProgress.builder()
                        .traineeId(traineeId)
                        .task(task)
                        .subtask(null)
                        .checkDefinition(checkDefinition)
                        .build());

        checkProgress.setCompleted(completed);
        checkProgress.setCompletedAt(completed ? Instant.now() : null);
        traineeCheckProgressRepository.save(checkProgress);

        return getTaskProgress(traineeId, taskId);
    }

    @Transactional
    public TraineeItemProgressResponse toggleSubtaskCheckProgress(
            UUID traineeId,
            Long subtaskId,
            Long checkDefinitionId,
            boolean completed,
            boolean isAdmin) {
        Subtask subtask = subtaskRepository.findById(subtaskId)
                .orElseThrow(() -> new ResourceNotFoundException("Subtask not found with ID: " + subtaskId));

        Task parentTask = subtask.getTask();
        if (!subtask.isActive() || parentTask == null || !parentTask.isActive()) {
            throw new BusinessRuleException("Cannot update progress on an inactive Subtask or Task.");
        }
        if (!checkAssignmentRepository.existsBySubtaskIdAndCheckDefinitionId(subtaskId, checkDefinitionId)) {
            throw new BusinessRuleException("Check Definition " + checkDefinitionId + " is not assigned to Subtask " + subtaskId + ".");
        }

        assertPhaseUnlockedIfProgressive(traineeId, parentTask.getPhase(), isAdmin);

        CheckDefinition checkDefinition = checkDefinitionRepository.findById(checkDefinitionId)
                .orElseThrow(() -> new ResourceNotFoundException("Check Definition not found with ID: " + checkDefinitionId));

        TraineeCheckProgress checkProgress = traineeCheckProgressRepository
                .findByTraineeIdAndSubtaskIdAndCheckDefinitionId(traineeId, subtaskId, checkDefinitionId)
                .orElseGet(() -> TraineeCheckProgress.builder()
                        .traineeId(traineeId)
                        .task(null)
                        .subtask(subtask)
                        .checkDefinition(checkDefinition)
                        .build());

        checkProgress.setCompleted(completed);
        checkProgress.setCompletedAt(completed ? Instant.now() : null);
        traineeCheckProgressRepository.save(checkProgress);

        return getSubtaskProgress(traineeId, subtaskId);
    }

    @Transactional
    public TraineeItemProgressResponse updateCompetencyProgress(UUID traineeId, Long subtaskId, CompetencyUpdateRequest request) {
        Subtask subtask = subtaskRepository.findById(subtaskId)
                .orElseThrow(() -> new ResourceNotFoundException("Subtask not found with ID: " + subtaskId));

        TraineeTaskProgress progress = legacyProgressRepository.findByTraineeIdAndSubtaskId(traineeId, subtaskId)
                .orElseGet(() -> TraineeTaskProgress.builder()
                        .traineeId(traineeId)
                        .subtask(subtask)
                        .build());

        boolean k = Boolean.TRUE.equals(request.getKnowledge());
        boolean p = Boolean.TRUE.equals(request.getPractice());
        boolean pr = Boolean.TRUE.equals(request.getPressure());
        boolean a = Boolean.TRUE.equals(request.getApplication());

        progress.setKnowledge(k);
        progress.setPractice(p);
        progress.setPressure(pr);
        progress.setApplication(a);

        TaskProgressStatus derivedStatus = DynamicProgressEngine.deriveStatus(k, p, pr, a);
        progress.setStatus(derivedStatus);

        Instant now = Instant.now();
        if (derivedStatus != TaskProgressStatus.NOT_STARTED && progress.getStartedAt() == null) {
            progress.setStartedAt(now);
        }

        if (derivedStatus == TaskProgressStatus.COMPLETED) {
            if (progress.getCompletedAt() == null) {
                progress.setCompletedAt(now);
            }
        } else {
            progress.setCompletedAt(null);
        }

        TraineeTaskProgress saved = legacyProgressRepository.save(progress);
        return TraineeItemProgressResponse.fromLegacyEntity(saved);
    }

    @Transactional(readOnly = true)
    public TraineeItemProgressResponse getTaskProgress(UUID traineeId, Long taskId) {
        Task task = taskRepository.findById(taskId)
                .orElseThrow(() -> new ResourceNotFoundException("Task not found with ID: " + taskId));

        if (subtaskRepository.existsByTaskId(taskId)) {
            throw new BusinessRuleException("Task " + taskId + " has subtasks; query progress on its subtasks instead.");
        }

        List<CheckAssignment> assignments = checkAssignmentRepository.findByTaskIdWithDefinition(taskId);
        List<TraineeCheckProgress> progressList = traineeCheckProgressRepository.findByTraineeIdAndTaskId(traineeId, taskId);

        Map<String, TraineeCheckProgress> progressMap = progressList.stream()
                .collect(Collectors.toMap(
                        p -> taskId + "_" + p.getCheckDefinition().getId(),
                        p -> p,
                        (a, b) -> a
                ));

        Long phaseId = task.getPhase() != null ? task.getPhase().getId() : null;
        return RoadmapProgressCalculator.buildItemProgress(
                traineeId,
                taskId,
                null,
                phaseId,
                task.getName(),
                assignments,
                progressMap,
                taskId
        );
    }

    @Transactional(readOnly = true)
    public TraineeItemProgressResponse getSubtaskProgress(UUID traineeId, Long subtaskId) {
        Subtask subtask = subtaskRepository.findById(subtaskId)
                .orElseThrow(() -> new ResourceNotFoundException("Subtask not found with ID: " + subtaskId));

        List<CheckAssignment> assignments = checkAssignmentRepository.findBySubtaskIdWithDefinition(subtaskId);
        List<TraineeCheckProgress> progressList = traineeCheckProgressRepository.findByTraineeIdAndSubtaskId(traineeId, subtaskId);

        Map<String, TraineeCheckProgress> progressMap = progressList.stream()
                .collect(Collectors.toMap(
                        p -> subtaskId + "_" + p.getCheckDefinition().getId(),
                        p -> p,
                        (a, b) -> a
                ));

        Long parentTaskId = subtask.getTask() != null ? subtask.getTask().getId() : null;
        Long phaseId = (subtask.getTask() != null && subtask.getTask().getPhase() != null)
                ? subtask.getTask().getPhase().getId() : null;
        return RoadmapProgressCalculator.buildItemProgress(
                traineeId,
                parentTaskId,
                subtaskId,
                phaseId,
                subtask.getTitle(),
                assignments,
                progressMap,
                subtaskId
        );
    }

    @Transactional(readOnly = true)
    public TraineeRoadmapProgressResponse calculateRoadmapProgress(UUID traineeId, Long roadmapId) {
        List<Level> levels = levelRepository.findAllLevelsWithPhasesInRoadmap(roadmapId);
        if (levels.isEmpty()) {
            return buildEmptyRoadmapProgress(traineeId, roadmapId);
        }

        Roadmap roadmap = levels.get(0).getRoadmap();
        if (roadmap == null) {
            roadmap = roadmapRepository.findById(roadmapId).orElseGet(() -> {
                Roadmap fallback = new Roadmap();
                fallback.setId(roadmapId);
                return fallback;
            });
        }

        return buildTraineeHierarchyFromLoadedLevels(traineeId, roadmap, levels).getProgressSummary();
    }

    @Transactional(readOnly = true)
    public TraineeRoadmapHierarchyResponse buildTraineeHierarchy(UUID traineeId, Roadmap roadmap) {
        List<Level> levels = levelRepository.findAllLevelsWithPhasesInRoadmap(roadmap.getId());
        return buildTraineeHierarchyFromLoadedLevels(traineeId, roadmap, levels);
    }

    private TraineeRoadmapHierarchyResponse buildTraineeHierarchyFromLoadedLevels(
            UUID traineeId,
            Roadmap roadmap,
            List<Level> levels) {

        List<Phase> loadedPhases = Collections.emptyList();
        if (!levels.isEmpty()) {
            // Queries 2 and 3 of the 3-query JOIN FETCH pattern to avoid MultipleBagFetchException
            loadedPhases = phaseRepository.findAllPhasesWithTasksInRoadmap(roadmap.getId());
            if (!loadedPhases.isEmpty()) {
                taskRepository.findAllTasksWithSubtasksInRoadmap(roadmap.getId());
            }
        }

        List<Long> activeLeafTaskIds = new ArrayList<>();
        List<Long> activeSubtaskIds = new ArrayList<>();

        for (Phase phase : loadedPhases) {
            if (phase.getTasks() == null) continue;
            for (Task task : phase.getTasks()) {
                if (task == null || !task.isActive()) continue;
                List<Subtask> subtasks = task.getSubtasks();
                if (subtasks == null || subtasks.isEmpty()) {
                    activeLeafTaskIds.add(task.getId());
                } else {
                    for (Subtask subtask : subtasks) {
                        if (subtask != null && subtask.isActive()) {
                            activeSubtaskIds.add(subtask.getId());
                        }
                    }
                }
            }
        }

        Map<Long, List<CheckAssignment>> taskAssignmentsByTaskId = activeLeafTaskIds.isEmpty()
                ? Collections.emptyMap()
                : checkAssignmentRepository.findByTaskIdInWithDefinition(activeLeafTaskIds).stream()
                        .collect(Collectors.groupingBy(a -> a.getTask().getId()));

        Map<Long, List<CheckAssignment>> subtaskAssignmentsBySubtaskId = activeSubtaskIds.isEmpty()
                ? Collections.emptyMap()
                : checkAssignmentRepository.findBySubtaskIdInWithDefinition(activeSubtaskIds).stream()
                        .collect(Collectors.groupingBy(a -> a.getSubtask().getId()));

        Map<String, TraineeCheckProgress> taskCheckProgressMap = activeLeafTaskIds.isEmpty()
                ? Collections.emptyMap()
                : traineeCheckProgressRepository
                        .findByTraineeIdAndTaskIdInWithDefinition(traineeId, activeLeafTaskIds).stream()
                        .collect(Collectors.toMap(
                                p -> p.getTask().getId() + "_" + p.getCheckDefinition().getId(),
                                p -> p,
                                (a, b) -> a
                        ));

        Map<String, TraineeCheckProgress> subtaskCheckProgressMap = activeSubtaskIds.isEmpty()
                ? Collections.emptyMap()
                : traineeCheckProgressRepository
                        .findByTraineeIdAndSubtaskIdInWithDefinition(traineeId, activeSubtaskIds).stream()
                        .collect(Collectors.toMap(
                                p -> p.getSubtask().getId() + "_" + p.getCheckDefinition().getId(),
                                p -> p,
                                (a, b) -> a
                        ));

        return RoadmapProgressCalculator.computeHierarchy(
                traineeId,
                roadmap,
                levels,
                taskAssignmentsByTaskId,
                subtaskAssignmentsBySubtaskId,
                taskCheckProgressMap,
                subtaskCheckProgressMap
        );
    }

    private void assertPhaseUnlockedIfProgressive(UUID traineeId, Phase phase, boolean isAdmin) {
        if (isAdmin || phase == null || phase.getLevel() == null || phase.getLevel().getRoadmap() == null) {
            return;
        }
        Roadmap roadmap = phase.getLevel().getRoadmap();
        if (roadmap.getAccessMode() != AccessMode.PROGRESSIVE) {
            return;
        }

        TraineeRoadmapHierarchyResponse hierarchy = buildTraineeHierarchy(traineeId, roadmap);
        boolean locked = hierarchy.getLevels().stream()
                .filter(l -> l.getPhases() != null)
                .flatMap(l -> l.getPhases().stream())
                .filter(p -> Objects.equals(p.getId(), phase.getId()))
                .findFirst()
                .map(TraineePhaseResponse::isLocked)
                .orElse(false);

        if (locked) {
            throw new BusinessRuleException("This phase is locked. Complete previous phases first.");
        }
    }

    private TraineeRoadmapProgressResponse buildEmptyRoadmapProgress(UUID traineeId, Long roadmapId) {
        return TraineeRoadmapProgressResponse.builder()
                .traineeId(traineeId)
                .roadmapId(roadmapId)
                .overallProgressPercentage(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP))
                .totalCurriculumWeight(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP))
                .earnedWeightedPoints(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP))
                .totalTasksCount(0)
                .completedTasksCount(0)
                .inProgressTasksCount(0)
                .build();
    }
}
