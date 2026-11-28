package com.aikichun.domain.roadmap.service;

import com.aikichun.common.exception.BusinessRuleException;
import com.aikichun.common.exception.ConflictException;
import com.aikichun.domain.check.entity.CheckDefinition;
import com.aikichun.domain.check.repository.CheckAssignmentRepository;
import com.aikichun.domain.check.repository.CheckDefinitionRepository;
import com.aikichun.domain.check.service.CheckDefinitionService;
import com.aikichun.domain.progress.repository.TraineeCheckProgressRepository;
import com.aikichun.domain.progress.repository.TraineeTaskProgressRepository;
import com.aikichun.domain.roadmap.dto.SubtaskCreateRequest;
import com.aikichun.domain.roadmap.dto.SubtaskMoveRequest;
import com.aikichun.domain.roadmap.dto.SubtaskResponse;
import com.aikichun.domain.roadmap.dto.TaskRequest;
import com.aikichun.domain.roadmap.dto.TaskResponse;
import com.aikichun.domain.roadmap.entity.Phase;
import com.aikichun.domain.roadmap.entity.Roadmap;
import com.aikichun.domain.roadmap.entity.Subtask;
import com.aikichun.domain.roadmap.entity.Task;
import com.aikichun.domain.roadmap.repository.PhaseRepository;
import com.aikichun.domain.roadmap.repository.RoadmapRepository;
import com.aikichun.domain.roadmap.repository.SubtaskRepository;
import com.aikichun.domain.roadmap.repository.TaskRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TaskAndSubtaskServiceTest {

    @Mock private RoadmapRepository roadmapRepository;
    @Mock private PhaseRepository phaseRepository;
    @Mock private TaskRepository taskRepository;
    @Mock private SubtaskRepository subtaskRepository;
    @Mock private PriorityTaskService priorityTaskService;
    @Mock private CheckAssignmentRepository checkAssignmentRepository;
    @Mock private CheckDefinitionRepository checkDefinitionRepository;
    @Mock private TraineeCheckProgressRepository traineeCheckProgressRepository;
    @Mock private TraineeTaskProgressRepository traineeTaskProgressRepository;

    private PhaseService phaseService;
    private TaskService taskService;
    private SubtaskService subtaskService;
    private CheckDefinitionService checkDefinitionService;

    private Roadmap roadmap;
    private Phase phase;
    private Task sampleTask;
    private Subtask sampleSubtask;

    @BeforeEach
    void setUp() {
        phaseService = new PhaseService(
                phaseRepository, roadmapRepository, taskRepository, subtaskRepository,
                traineeCheckProgressRepository, traineeTaskProgressRepository);
        taskService = new TaskService(
                taskRepository, subtaskRepository, phaseService, priorityTaskService,
                checkAssignmentRepository, checkDefinitionRepository,
                traineeCheckProgressRepository, traineeTaskProgressRepository);
        subtaskService = new SubtaskService(
                subtaskRepository, taskRepository, checkAssignmentRepository, checkDefinitionRepository,
                traineeCheckProgressRepository, traineeTaskProgressRepository);
        checkDefinitionService = new CheckDefinitionService(
                checkDefinitionRepository, checkAssignmentRepository, traineeCheckProgressRepository);

        roadmap = Roadmap.builder().name("Roadmap").isActive(true).build();
        roadmap.setId(1L);

        phase = Phase.builder().roadmap(roadmap).name("Phase 1").position(1).weight(BigDecimal.TEN).build();
        phase.setId(10L);

        sampleTask = Task.builder().phase(phase).name("Leaf Task").position(1).weight(BigDecimal.TEN).active(true).build();
        sampleTask.setId(100L);

        sampleSubtask = Subtask.builder().task(sampleTask).title("Subtask 1").position(1).weight(BigDecimal.TEN).isMain(true).active(true).build();
        sampleSubtask.setId(1000L);
    }

    @Test
    @DisplayName("Should reject assigning checks to a Container Task (even if its subtasks are inactive)")
    void testAssignChecksToContainerTaskRejected() {
        when(taskRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(sampleTask));
        when(subtaskRepository.existsByTaskId(100L)).thenReturn(true);

        TaskRequest req = TaskRequest.builder()
                .phaseId(10L)
                .name("Container")
                .weight(BigDecimal.TEN)
                .checkDefinitionIds(List.of(1L))
                .build();

        assertThrows(BusinessRuleException.class, () -> taskService.updateTask(100L, req));
        verify(taskRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should reject adding a Subtask to a Leaf Task that still has task-level check assignments")
    void testCreateSubtaskOnLeafTaskWithChecksRejected() {
        when(taskRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(sampleTask));
        when(checkAssignmentRepository.existsByTaskId(100L)).thenReturn(true);

        SubtaskCreateRequest req = SubtaskCreateRequest.builder().title("Child").weight(BigDecimal.TEN).build();

        assertThrows(ConflictException.class, () -> subtaskService.createSubtask(100L, req));
        verify(subtaskRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should reject adding a Subtask to a Leaf Task with completed trainee check progress")
    void testCreateSubtaskOnLeafTaskWithCompletedProgressRejected() {
        when(taskRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(sampleTask));
        when(checkAssignmentRepository.existsByTaskId(100L)).thenReturn(false);
        when(traineeCheckProgressRepository.existsByTaskIdAndCompletedTrue(100L)).thenReturn(true);

        SubtaskCreateRequest req = SubtaskCreateRequest.builder().title("Child").weight(BigDecimal.TEN).build();

        assertThrows(ConflictException.class, () -> subtaskService.createSubtask(100L, req));
        verify(subtaskRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should purge stale completed=false rows and allow Subtask creation when no checks or completed progress exist")
    void testCreateSubtaskPurgesStaleUncheckedRows() {
        when(taskRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(sampleTask));
        when(checkAssignmentRepository.existsByTaskId(100L)).thenReturn(false);
        when(traineeCheckProgressRepository.existsByTaskIdAndCompletedTrue(100L)).thenReturn(false);
        when(subtaskRepository.findMaxPositionByTaskId(100L)).thenReturn(0);
        when(subtaskRepository.save(any(Subtask.class))).thenAnswer(inv -> {
            Subtask s = inv.getArgument(0);
            s.setId(2000L);
            return s;
        });
        when(checkAssignmentRepository.findBySubtaskIdWithDefinition(2000L)).thenReturn(List.of());

        SubtaskCreateRequest req = SubtaskCreateRequest.builder().title("Child").weight(BigDecimal.TEN).build();
        SubtaskResponse created = subtaskService.createSubtask(100L, req);

        assertEquals(2000L, created.getId());
        verify(traineeCheckProgressRepository).deleteByTaskIdAndCompletedFalse(100L);
    }

    @Test
    @DisplayName("Moving a Subtask across Tasks resets isMain and enforces Leaf->Container guard on target")
    void testMoveSubtaskAcrossTasksResetsIsMain() {
        Task targetTask = Task.builder().phase(phase).name("Target").position(2).weight(BigDecimal.TEN).active(true).build();
        targetTask.setId(200L);

        when(subtaskRepository.findById(1000L)).thenReturn(Optional.of(sampleSubtask));
        when(taskRepository.findByIdForUpdate(200L)).thenReturn(Optional.of(targetTask));
        when(checkAssignmentRepository.existsByTaskId(200L)).thenReturn(false);
        when(traineeCheckProgressRepository.existsByTaskIdAndCompletedTrue(200L)).thenReturn(false);
        when(subtaskRepository.findMaxPositionByTaskId(200L)).thenReturn(1);
        when(subtaskRepository.save(any(Subtask.class))).thenAnswer(inv -> inv.getArgument(0));
        when(checkAssignmentRepository.findBySubtaskIdWithDefinition(1000L)).thenReturn(List.of());

        SubtaskResponse moved = subtaskService.moveSubtask(1000L, SubtaskMoveRequest.builder().targetTaskId(200L).build());

        assertEquals(200L, moved.getTaskId());
        assertFalse(moved.isMain());
    }

    @Test
    @DisplayName("Should reject physical DELETE on Subtask, Task, Phase, and CheckDefinition when trainee progress exists")
    void testDeleteGuardsAcrossAllLayers() {
        // Subtask guard
        when(subtaskRepository.findById(1000L)).thenReturn(Optional.of(sampleSubtask));
        when(traineeCheckProgressRepository.existsBySubtaskId(1000L)).thenReturn(true);
        assertThrows(ConflictException.class, () -> subtaskService.deleteSubtask(1000L));
        verify(subtaskRepository, never()).delete(any());

        // Task guard (child subtask progress)
        when(taskRepository.findById(100L)).thenReturn(Optional.of(sampleTask));
        when(traineeCheckProgressRepository.existsByTaskId(100L)).thenReturn(false);
        when(subtaskRepository.findAllIdsByTaskId(100L)).thenReturn(List.of(1000L));
        when(traineeCheckProgressRepository.existsBySubtaskIdIn(List.of(1000L))).thenReturn(true);
        assertThrows(ConflictException.class, () -> taskService.deleteTask(100L));
        verify(taskRepository, never()).delete(any());

        // Phase guard (descendant progress)
        when(phaseRepository.findById(10L)).thenReturn(Optional.of(phase));
        when(taskRepository.findAllIdsByPhaseId(10L)).thenReturn(List.of(100L));
        when(subtaskRepository.findAllIdsByPhaseId(10L)).thenReturn(List.of(1000L));
        when(traineeCheckProgressRepository.existsByTaskIdIn(List.of(100L))).thenReturn(true);
        assertThrows(ConflictException.class, () -> phaseService.deletePhase(10L));
        verify(phaseRepository, never()).delete(any());

        // CheckDefinition guard (historical progress even when unassigned)
        CheckDefinition def = CheckDefinition.builder().name("Posture").build();
        def.setId(5L);
        when(checkDefinitionRepository.findById(5L)).thenReturn(Optional.of(def));
        when(checkAssignmentRepository.countByCheckDefinitionId(5L)).thenReturn(0L);
        when(traineeCheckProgressRepository.existsByCheckDefinitionId(5L)).thenReturn(true);
        assertThrows(ConflictException.class, () -> checkDefinitionService.deleteCheckDefinition(5L));
        verify(checkDefinitionRepository, never()).delete(any());
    }

    @Test
    @DisplayName("Should reject blank Task name on update regardless of subtask count (0 or >=1 subtasks)")
    void testUpdateTaskBlankNameRejectedRegardlessOfSubtaskCount() {
        when(taskRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(sampleTask));
        TaskRequest blankReq = TaskRequest.builder()
                .phaseId(10L)
                .name("   ")
                .weight(BigDecimal.TEN)
                .build();

        // 0 subtasks
        when(subtaskRepository.existsByTaskId(100L)).thenReturn(false);
        assertThrows(BusinessRuleException.class, () -> taskService.updateTask(100L, blankReq));

        // >= 1 subtasks
        when(subtaskRepository.existsByTaskId(100L)).thenReturn(true);
        assertThrows(BusinessRuleException.class, () -> taskService.updateTask(100L, blankReq));
        verify(taskRepository, never()).save(any());
    }

    @Test
    @DisplayName("Deleting last Subtask leaves parent Task intact with hasSubtasks=false")
    void testDeleteLastSubtaskPreservesParentTask() {
        when(subtaskRepository.findById(1000L)).thenReturn(Optional.of(sampleSubtask));
        when(traineeCheckProgressRepository.existsBySubtaskId(1000L)).thenReturn(false);
        when(traineeTaskProgressRepository.existsBySubtaskId(1000L)).thenReturn(false);

        subtaskService.deleteSubtask(1000L);
        verify(subtaskRepository).delete(sampleSubtask);

        when(subtaskRepository.findByTaskIdOrderByPositionAsc(100L)).thenReturn(List.of());
        when(checkAssignmentRepository.findByTaskIdWithDefinition(100L)).thenReturn(List.of());
        TaskResponse hydrated = taskService.toHydratedResponse(sampleTask);

        assertFalse(hydrated.isHasSubtasks());
        assertEquals("Leaf Task", hydrated.getName());
        assertTrue(hydrated.getSubtasks().isEmpty());
    }

    @Test
    @DisplayName("Should soft-deactivate Task and Subtask without deleting")
    void testSoftDeactivateTaskAndSubtask() {
        when(taskRepository.findById(100L)).thenReturn(Optional.of(sampleTask));
        when(taskRepository.save(any(Task.class))).thenAnswer(inv -> inv.getArgument(0));
        when(subtaskRepository.findByTaskIdOrderByPositionAsc(100L)).thenReturn(List.of());
        when(checkAssignmentRepository.findByTaskIdWithDefinition(100L)).thenReturn(List.of());

        TaskResponse deactivatedTask = taskService.deactivateTask(100L);
        assertFalse(deactivatedTask.isActive());

        when(subtaskRepository.findById(1000L)).thenReturn(Optional.of(sampleSubtask));
        when(subtaskRepository.save(any(Subtask.class))).thenAnswer(inv -> inv.getArgument(0));
        when(checkAssignmentRepository.findBySubtaskIdWithDefinition(1000L)).thenReturn(List.of());

        SubtaskResponse deactivatedSub = subtaskService.deactivateSubtask(1000L);
        assertFalse(deactivatedSub.isActive());
        assertTrue(sampleTask.getName().equals("Leaf Task"));
    }
}
