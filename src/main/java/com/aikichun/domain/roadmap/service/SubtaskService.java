package com.aikichun.domain.roadmap.service;

import com.aikichun.common.exception.BusinessRuleException;
import com.aikichun.common.exception.ConflictException;
import com.aikichun.common.exception.ResourceNotFoundException;
import com.aikichun.domain.check.dto.CheckDefinitionResponse;
import com.aikichun.domain.check.entity.CheckAssignment;
import com.aikichun.domain.check.entity.CheckDefinition;
import com.aikichun.domain.check.repository.CheckAssignmentRepository;
import com.aikichun.domain.check.repository.CheckDefinitionRepository;
import com.aikichun.domain.progress.repository.TraineeCheckProgressRepository;
import com.aikichun.domain.progress.repository.TraineeTaskProgressRepository;
import com.aikichun.domain.roadmap.dto.SubtaskCreateRequest;
import com.aikichun.domain.roadmap.dto.SubtaskMoveRequest;
import com.aikichun.domain.roadmap.dto.SubtaskReorderRequest;
import com.aikichun.domain.roadmap.dto.SubtaskResponse;
import com.aikichun.domain.roadmap.dto.SubtaskUpdateRequest;
import com.aikichun.domain.roadmap.entity.Subtask;
import com.aikichun.domain.roadmap.entity.Task;
import com.aikichun.domain.roadmap.repository.SubtaskRepository;
import com.aikichun.domain.roadmap.repository.TaskRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class SubtaskService {

    private final SubtaskRepository subtaskRepository;
    private final TaskRepository taskRepository;
    private final CheckAssignmentRepository checkAssignmentRepository;
    private final CheckDefinitionRepository checkDefinitionRepository;
    private final TraineeCheckProgressRepository traineeCheckProgressRepository;
    private final TraineeTaskProgressRepository traineeTaskProgressRepository;

    @Transactional
    public SubtaskResponse createSubtask(Long taskId, SubtaskCreateRequest request) {
        Task parentTask = taskRepository.findByIdForUpdate(taskId)
                .orElseThrow(() -> new ResourceNotFoundException("Task not found with ID: " + taskId));

        BigDecimal weight = request.getWeight() != null ? request.getWeight() : BigDecimal.valueOf(10.00);
        if (weight.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Subtask weight must be greater than zero");
        }

        boolean isInitialConversion = !subtaskRepository.existsByTaskId(taskId);
        int position;
        boolean isMain;

        if (isInitialConversion) {
            // Preserve the original Task's information, checks, and trainee progress as the Main Subtask (position 1)
            convertTaskToContainerWithMainSubtask(parentTask);
            position = (request.getPosition() != null && request.getPosition() > 1)
                    ? request.getPosition()
                    : 2;
            isMain = false;
        } else {
            position = (request.getPosition() != null && request.getPosition() > 0)
                    ? request.getPosition()
                    : subtaskRepository.findMaxPositionByTaskId(taskId) + 1;

            isMain = Boolean.TRUE.equals(request.getIsMain());
            if (isMain) {
                subtaskRepository.resetMainSubtaskInTask(taskId);
            }
        }

        Subtask subtask = Subtask.builder()
                .task(parentTask)
                .code(normalizeOptionalString(request.getCode()))
                .title(request.getTitle().trim())
                .description(normalizeOptionalString(request.getDescription()))
                .link(normalizeOptionalString(request.getLink()))
                .weight(weight)
                .position(position)
                .isMain(isMain)
                .active(request.getActive() != null ? request.getActive() : true)
                .build();

        Subtask saved = subtaskRepository.save(subtask);

        if (request.getCheckDefinitionIds() != null && !request.getCheckDefinitionIds().isEmpty()) {
            syncSubtaskCheckAssignments(saved, request.getCheckDefinitionIds());
        }

        return SubtaskResponse.fromEntity(saved, getCheckResponsesForSubtask(saved.getId()));
    }

    @Transactional
    public SubtaskResponse updateSubtask(Long id, SubtaskUpdateRequest request) {
        Subtask subtask = findSubtaskEntity(id);

        if (request.getCode() != null) {
            subtask.setCode(normalizeOptionalString(request.getCode()));
        }
        if (request.getTitle() != null) {
            subtask.setTitle(request.getTitle().trim());
        }
        if (request.getDescription() != null) {
            subtask.setDescription(normalizeOptionalString(request.getDescription()));
        }
        if (request.getLink() != null) {
            subtask.setLink(normalizeOptionalString(request.getLink()));
        }
        if (request.getWeight() != null) {
            if (request.getWeight().compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException("Subtask weight must be greater than zero");
            }
            subtask.setWeight(request.getWeight());
        }
        if (request.getActive() != null) {
            subtask.setActive(request.getActive());
        }

        Subtask updated = subtaskRepository.save(subtask);

        if (request.getCheckDefinitionIds() != null) {
            syncSubtaskCheckAssignments(updated, request.getCheckDefinitionIds());
        }

        return SubtaskResponse.fromEntity(updated, getCheckResponsesForSubtask(updated.getId()));
    }

    @Transactional
    public SubtaskResponse updateSubtaskWeight(Long id, BigDecimal weight) {
        Subtask subtask = findSubtaskEntity(id);
        if (weight == null || weight.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Subtask weight must be greater than zero");
        }
        subtask.setWeight(weight);
        Subtask updated = subtaskRepository.save(subtask);
        return SubtaskResponse.fromEntity(updated, getCheckResponsesForSubtask(updated.getId()));
    }

    @Transactional
    public SubtaskResponse deactivateSubtask(Long id) {
        Subtask subtask = findSubtaskEntity(id);
        subtask.setActive(false);
        Subtask updated = subtaskRepository.save(subtask);
        return SubtaskResponse.fromEntity(updated, getCheckResponsesForSubtask(updated.getId()));
    }

    @Transactional
    public void deleteSubtask(Long id) {
        Subtask subtask = findSubtaskEntity(id);

        if (traineeCheckProgressRepository.existsBySubtaskId(id)
                || traineeTaskProgressRepository.existsBySubtaskId(id)) {
            throw new ConflictException(
                    "Cannot delete subtask with existing trainee progress. Deactivate the subtask instead.");
        }

        checkAssignmentRepository.deleteBySubtaskId(id);
        subtaskRepository.delete(subtask);
    }

    @Transactional
    public List<SubtaskResponse> reorderSubtasks(Long taskId, List<SubtaskReorderRequest> requests) {
        taskRepository.findById(taskId)
                .orElseThrow(() -> new ResourceNotFoundException("Task not found with ID: " + taskId));

        for (SubtaskReorderRequest req : requests) {
            Subtask subtask = subtaskRepository.findByIdAndTaskId(req.getSubtaskId(), taskId)
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Subtask " + req.getSubtaskId() + " not found in Task " + taskId));
            subtask.setPosition(req.getPosition());
            subtaskRepository.save(subtask);
        }

        List<Subtask> ordered = subtaskRepository.findByTaskIdOrderByPositionAsc(taskId);
        if (ordered.isEmpty()) {
            return Collections.emptyList();
        }

        List<Long> subtaskIds = ordered.stream().map(Subtask::getId).toList();
        Map<Long, List<CheckDefinitionResponse>> checksMap = checkAssignmentRepository
                .findBySubtaskIdInWithDefinition(subtaskIds).stream()
                .collect(Collectors.groupingBy(
                        a -> a.getSubtask().getId(),
                        Collectors.mapping(
                                a -> CheckDefinitionResponse.fromEntity(a.getCheckDefinition()),
                                Collectors.toList()
                        )
                ));

        return ordered.stream()
                .map(s -> SubtaskResponse.fromEntity(s, checksMap.getOrDefault(s.getId(), Collections.emptyList())))
                .toList();
    }

    @Transactional
    public SubtaskResponse moveSubtask(Long subtaskId, SubtaskMoveRequest request) {
        Subtask subtask = findSubtaskEntity(subtaskId);
        Task sourceTask = subtask.getTask();
        Long sourceTaskId = sourceTask.getId();
        Long targetTaskId = request.getTargetTaskId();

        Task targetTask = taskRepository.findByIdForUpdate(targetTaskId)
                .orElseThrow(() -> new ResourceNotFoundException("Target Task not found with ID: " + targetTaskId));

        Long sourceRoadmapId = (sourceTask.getPhase() != null
                && sourceTask.getPhase().getLevel() != null
                && sourceTask.getPhase().getLevel().getRoadmap() != null)
                ? sourceTask.getPhase().getLevel().getRoadmap().getId() : null;
        Long targetRoadmapId = (targetTask.getPhase() != null
                && targetTask.getPhase().getLevel() != null
                && targetTask.getPhase().getLevel().getRoadmap() != null)
                ? targetTask.getPhase().getLevel().getRoadmap().getId() : null;

        if (sourceRoadmapId != null && targetRoadmapId != null && !Objects.equals(sourceRoadmapId, targetRoadmapId)) {
            throw new BusinessRuleException("Cannot move a subtask across different roadmaps.");
        }

        boolean changingParent = !Objects.equals(sourceTaskId, targetTaskId);
        boolean targetConverted = false;
        if (changingParent) {
            if (!subtaskRepository.existsByTaskId(targetTaskId)) {
                convertTaskToContainerWithMainSubtask(targetTask);
                targetConverted = true;
            }
            subtask.setMain(false);
        }

        int targetPosition;
        if (targetConverted) {
            targetPosition = (request.getTargetPosition() != null && request.getTargetPosition() > 1)
                    ? request.getTargetPosition()
                    : 2;
        } else {
            targetPosition = (request.getTargetPosition() != null && request.getTargetPosition() > 0)
                    ? request.getTargetPosition()
                    : subtaskRepository.findMaxPositionByTaskId(targetTaskId) + 1;
        }

        subtask.setTask(targetTask);
        subtask.setPosition(targetPosition);

        Subtask updated = subtaskRepository.save(subtask);
        return SubtaskResponse.fromEntity(updated, getCheckResponsesForSubtask(updated.getId()));
    }

    @Transactional
    public SubtaskResponse setMainSubtask(Long subtaskId) {
        Subtask subtask = findSubtaskEntity(subtaskId);
        Long taskId = subtask.getTask().getId();

        subtaskRepository.resetMainSubtaskInTask(taskId);
        // Re-fetch after bulk update clears persistence context
        Subtask refreshed = findSubtaskEntity(subtaskId);
        refreshed.setMain(true);
        Subtask updated = subtaskRepository.save(refreshed);
        return SubtaskResponse.fromEntity(updated, getCheckResponsesForSubtask(updated.getId()));
    }

    @Transactional
    public void removeMainSubtask(Long taskId) {
        taskRepository.findById(taskId)
                .orElseThrow(() -> new ResourceNotFoundException("Task not found with ID: " + taskId));
        subtaskRepository.resetMainSubtaskInTask(taskId);
    }

    public Subtask findSubtaskEntity(Long id) {
        return subtaskRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Subtask not found with ID: " + id));
    }

    public List<CheckDefinitionResponse> getCheckResponsesForSubtask(Long subtaskId) {
        return checkAssignmentRepository.findBySubtaskIdWithDefinition(subtaskId).stream()
                .map(a -> CheckDefinitionResponse.fromEntity(a.getCheckDefinition()))
                .toList();
    }

    /**
     * Converts a 0-subtask Task into a container Task without losing any of its
     * metadata, assigned checks, or recorded trainee progress:
     * 1. Copies the Task's metadata into Subtask #1 marked as Main (isMain = true, position = 1).
     * 2. Atomically migrates check_assignments, trainee_check_progress, and legacy trainee_task_progress
     *    from task_id to the new Main Subtask's subtask_id.
     */
    private Subtask convertTaskToContainerWithMainSubtask(Task parentTask) {
        Long taskId = parentTask.getId();
        BigDecimal preservedWeight = (parentTask.getWeight() != null && parentTask.getWeight().compareTo(BigDecimal.ZERO) > 0)
                ? parentTask.getWeight()
                : BigDecimal.valueOf(10.00);

        Subtask mainSubtask = Subtask.builder()
                .task(parentTask)
                .code(parentTask.getCode())
                .title(parentTask.getName())
                .description(parentTask.getDescription())
                .link(parentTask.getLink())
                .weight(preservedWeight)
                .position(1)
                .isMain(true)
                .active(parentTask.isActive())
                .build();

        Subtask savedMain = subtaskRepository.saveAndFlush(mainSubtask);

        checkAssignmentRepository.migrateTaskAssignmentsToSubtask(taskId, savedMain);
        traineeCheckProgressRepository.migrateTaskProgressToSubtask(taskId, savedMain);
        traineeTaskProgressRepository.migrateTaskProgressToSubtask(taskId, savedMain);

        return savedMain;
    }

    private void syncSubtaskCheckAssignments(Subtask subtask, List<Long> checkDefinitionIds) {
        checkAssignmentRepository.deleteBySubtaskId(subtask.getId());
        if (checkDefinitionIds == null || checkDefinitionIds.isEmpty()) {
            return;
        }

        List<Long> distinctIds = checkDefinitionIds.stream().distinct().toList();
        for (Long checkDefId : distinctIds) {
            CheckDefinition def = checkDefinitionRepository.findById(checkDefId)
                    .orElseThrow(() -> new ResourceNotFoundException("Check Definition not found with ID: " + checkDefId));
            CheckAssignment assignment = CheckAssignment.builder()
                    .task(null)
                    .subtask(subtask)
                    .checkDefinition(def)
                    .build();
            checkAssignmentRepository.save(assignment);
        }
    }

    private String normalizeOptionalString(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
