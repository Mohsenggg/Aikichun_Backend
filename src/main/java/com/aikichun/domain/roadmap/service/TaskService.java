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
import com.aikichun.domain.roadmap.dto.SubtaskResponse;
import com.aikichun.domain.roadmap.dto.TaskReorderRequest;
import com.aikichun.domain.roadmap.dto.TaskRequest;
import com.aikichun.domain.roadmap.dto.TaskResponse;
import com.aikichun.domain.roadmap.entity.Phase;
import com.aikichun.domain.roadmap.entity.PriorityTask;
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
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TaskService {

    private final TaskRepository taskRepository;
    private final SubtaskRepository subtaskRepository;
    private final PhaseService phaseService;
    private final PriorityTaskService priorityTaskService;
    private final CheckAssignmentRepository checkAssignmentRepository;
    private final CheckDefinitionRepository checkDefinitionRepository;
    private final TraineeCheckProgressRepository traineeCheckProgressRepository;
    private final TraineeTaskProgressRepository traineeTaskProgressRepository;

    @Transactional
    public TaskResponse createTask(TaskRequest request) {
        String name = request.getName() != null ? request.getName().trim() : "";
        if (name.isEmpty()) {
            throw new BusinessRuleException("Task name is required.");
        }

        Phase phase = phaseService.findPhaseEntity(request.getPhaseId());
        Long roadmapId = resolveRoadmapId(phase);

        String code = normalizeOptionalString(request.getCode());
        if (code != null && roadmapId != null && taskRepository.existsByRoadmapIdAndCodeIgnoreCase(roadmapId, code, null)) {
            throw new ConflictException("Task code '" + code + "' is already in use in this roadmap.");
        }

        PriorityTask priority = request.getPriorityId() != null
                ? priorityTaskService.findPriorityTaskEntity(request.getPriorityId())
                : null;

        int position = (request.getPosition() != null && request.getPosition() > 0)
                ? request.getPosition()
                : taskRepository.findMaxPositionByPhaseId(phase.getId()) + 1;

        BigDecimal weight = request.getWeight() != null ? request.getWeight() : BigDecimal.valueOf(10.00);
        if (weight.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Task weight must be greater than zero");
        }

        Task task = Task.builder()
                .phase(phase)
                .priority(priority)
                .code(code)
                .name(name)
                .description(normalizeOptionalString(request.getDescription()))
                .link(normalizeOptionalString(request.getLink()))
                .weight(weight)
                .position(position)
                .active(request.getActive() != null ? request.getActive() : true)
                .build();

        Task saved = taskRepository.save(task);

        if (request.getCheckDefinitionIds() != null && !request.getCheckDefinitionIds().isEmpty()) {
            syncTaskCheckAssignments(saved, request.getCheckDefinitionIds());
        }

        return toHydratedResponse(saved);
    }

    @Transactional
    public TaskResponse updateTask(Long id, TaskRequest request) {
        Task task = taskRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Task not found with ID: " + id));

        boolean hasSubtasks = subtaskRepository.existsByTaskId(id);

        if (hasSubtasks && request.getCheckDefinitionIds() != null && !request.getCheckDefinitionIds().isEmpty()) {
            throw new BusinessRuleException(
                    "Cannot assign checks directly to a Task that has subtasks. Assign checks to its subtasks instead.");
        }

        Phase targetPhase = task.getPhase();
        if (request.getPhaseId() != null && !request.getPhaseId().equals(task.getPhase().getId())) {
            targetPhase = phaseService.findPhaseEntity(request.getPhaseId());
            Long sourceRoadmapId = resolveRoadmapId(task.getPhase());
            Long targetRoadmapId = resolveRoadmapId(targetPhase);
            if (sourceRoadmapId != null && targetRoadmapId != null && !sourceRoadmapId.equals(targetRoadmapId)) {
                throw new BusinessRuleException("Cannot move a task across different roadmaps.");
            }
            task.setPhase(targetPhase);
        }

        Long roadmapId = resolveRoadmapId(targetPhase);

        if (request.getCode() != null) {
            String code = request.getCode().trim();
            if (!code.isEmpty()) {
                if (roadmapId != null && taskRepository.existsByRoadmapIdAndCodeIgnoreCase(roadmapId, code, task.getId())) {
                    throw new ConflictException("Task code '" + code + "' is already in use in this roadmap.");
                }
                task.setCode(code);
            } else {
                task.setCode(null);
            }
        }

        if (request.getPriorityId() != null) {
            task.setPriority(priorityTaskService.findPriorityTaskEntity(request.getPriorityId()));
        } else {
            task.setPriority(null);
        }

        if (request.getName() != null) {
            String trimmedName = request.getName().trim();
            if (trimmedName.isEmpty()) {
                throw new BusinessRuleException("Task name is required.");
            }
            task.setName(trimmedName);
        } else if (task.getName() == null || task.getName().trim().isEmpty()) {
            throw new BusinessRuleException("Task name is required.");
        }

        if (request.getDescription() != null) {
            task.setDescription(normalizeOptionalString(request.getDescription()));
        }
        if (request.getLink() != null) {
            task.setLink(normalizeOptionalString(request.getLink()));
        }
        if (request.getWeight() != null) {
            if (request.getWeight().compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException("Task weight must be greater than zero");
            }
            task.setWeight(request.getWeight());
        }
        if (request.getPosition() != null && request.getPosition() > 0) {
            task.setPosition(request.getPosition());
        }
        if (request.getActive() != null) {
            task.setActive(request.getActive());
        }

        Task updated = taskRepository.save(task);

        if (!hasSubtasks && request.getCheckDefinitionIds() != null) {
            syncTaskCheckAssignments(updated, request.getCheckDefinitionIds());
        }

        return toHydratedResponse(updated);
    }

    @Transactional
    public TaskResponse updateTaskWeight(Long id, BigDecimal weight) {
        Task task = findTaskEntity(id);
        if (weight == null || weight.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Task weight must be greater than zero");
        }
        task.setWeight(weight);
        Task updated = taskRepository.save(task);
        return toHydratedResponse(updated);
    }

    @Transactional
    public TaskResponse deactivateTask(Long id) {
        Task task = findTaskEntity(id);
        task.setActive(false);
        Task updated = taskRepository.save(task);
        return toHydratedResponse(updated);
    }

    @Transactional
    public void deleteTask(Long id) {
        Task task = findTaskEntity(id);

        boolean hasDirectProgress = traineeCheckProgressRepository.existsByTaskId(id)
                || traineeTaskProgressRepository.existsByTaskId(id);
        List<Long> subtaskIds = subtaskRepository.findAllIdsByTaskId(id);
        boolean hasSubtaskProgress = !subtaskIds.isEmpty()
                && (traineeCheckProgressRepository.existsBySubtaskIdIn(subtaskIds)
                || traineeTaskProgressRepository.existsBySubtaskIdIn(subtaskIds));

        if (hasDirectProgress || hasSubtaskProgress) {
            throw new ConflictException(
                    "Cannot delete task with existing trainee progress. Deactivate the task instead.");
        }

        checkAssignmentRepository.deleteByTaskId(id);
        taskRepository.delete(task);
    }

    @Transactional
    public List<TaskResponse> reorderTasks(List<TaskReorderRequest> requests) {
        for (TaskReorderRequest req : requests) {
            Task task = findTaskEntity(req.getId());
            task.setPosition(req.getPosition());
            taskRepository.save(task);
        }
        return requests.stream()
                .map(r -> toHydratedResponse(findTaskEntity(r.getId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public TaskResponse getTask(Long id) {
        return toHydratedResponse(findTaskEntity(id));
    }

    public Task findTaskEntity(Long id) {
        return taskRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Task not found with ID: " + id));
    }

    public TaskResponse toHydratedResponse(Task task) {
        List<Subtask> subtasks = subtaskRepository.findByTaskIdOrderByPositionAsc(task.getId());
        boolean hasSubtasks = !subtasks.isEmpty();

        if (hasSubtasks) {
            List<Long> subtaskIds = subtasks.stream().map(Subtask::getId).toList();
            Map<Long, List<CheckDefinitionResponse>> subtaskChecksMap = checkAssignmentRepository
                    .findBySubtaskIdInWithDefinition(subtaskIds).stream()
                    .collect(Collectors.groupingBy(
                            a -> a.getSubtask().getId(),
                            Collectors.mapping(
                                    a -> CheckDefinitionResponse.fromEntity(a.getCheckDefinition()),
                                    Collectors.toList()
                            )
                    ));
            List<SubtaskResponse> subtaskResponses = subtasks.stream()
                    .map(s -> SubtaskResponse.fromEntity(s, subtaskChecksMap.getOrDefault(s.getId(), Collections.emptyList())))
                    .toList();
            return TaskResponse.fromEntity(task, true, Collections.emptyList(), subtaskResponses);
        } else {
            List<CheckDefinitionResponse> taskChecks = checkAssignmentRepository
                    .findByTaskIdWithDefinition(task.getId()).stream()
                    .map(a -> CheckDefinitionResponse.fromEntity(a.getCheckDefinition()))
                    .toList();
            return TaskResponse.fromEntity(task, false, taskChecks, Collections.emptyList());
        }
    }

    private void syncTaskCheckAssignments(Task task, List<Long> checkDefinitionIds) {
        checkAssignmentRepository.deleteByTaskId(task.getId());
        if (checkDefinitionIds == null || checkDefinitionIds.isEmpty()) {
            return;
        }

        List<Long> distinctIds = checkDefinitionIds.stream().distinct().toList();
        for (Long checkDefId : distinctIds) {
            CheckDefinition def = checkDefinitionRepository.findById(checkDefId)
                    .orElseThrow(() -> new ResourceNotFoundException("Check Definition not found with ID: " + checkDefId));
            CheckAssignment assignment = CheckAssignment.builder()
                    .task(task)
                    .subtask(null)
                    .checkDefinition(def)
                    .build();
            checkAssignmentRepository.save(assignment);
        }
    }

    private Long resolveRoadmapId(Phase phase) {
        if (phase == null || phase.getLevel() == null || phase.getLevel().getRoadmap() == null) {
            return null;
        }
        return phase.getLevel().getRoadmap().getId();
    }

    private String normalizeOptionalString(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
