package com.aikichun.domain.roadmap.service;

import com.aikichun.common.exception.BusinessRuleException;
import com.aikichun.common.exception.ConflictException;
import com.aikichun.domain.check.dto.CheckDefinitionRequest;
import com.aikichun.domain.check.dto.CheckDefinitionResponse;
import com.aikichun.domain.check.service.CheckDefinitionService;
import com.aikichun.domain.progress.dto.TraineeItemProgressResponse;
import com.aikichun.domain.progress.service.TraineeProgressService;
import com.aikichun.domain.roadmap.dto.PhaseRequest;
import com.aikichun.domain.roadmap.dto.PhaseResponse;
import com.aikichun.domain.roadmap.dto.RoadmapHierarchyResponse;
import com.aikichun.domain.roadmap.dto.SubtaskCreateRequest;
import com.aikichun.domain.roadmap.dto.SubtaskResponse;
import com.aikichun.domain.roadmap.dto.TaskRequest;
import com.aikichun.domain.roadmap.dto.TaskResponse;
import com.aikichun.domain.roadmap.dto.TraineePhaseResponse;
import com.aikichun.domain.roadmap.dto.TraineeRoadmapHierarchyResponse;
import com.aikichun.domain.roadmap.dto.TraineeTaskResponse;
import com.aikichun.user.entites.User;
import com.aikichun.user.repo.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Full-stack database integration tests running against PostgreSQL + Flyway V6 + Hibernate ddl-auto=validate.
 * Each test rolls back cleanly via @Transactional so local dev data remains untouched.
 */
@SpringBootTest
@Transactional
class Step1DatabaseIntegrationTest {

    @Autowired private RoadmapService roadmapService;
    @Autowired private PhaseService phaseService;
    @Autowired private TaskService taskService;
    @Autowired private SubtaskService subtaskService;
    @Autowired private CheckDefinitionService checkDefinitionService;
    @Autowired private TraineeProgressService traineeProgressService;
    @Autowired private UserRepository userRepository;

    @Test
    @DisplayName("Migrated DB hierarchy (V7) loads cleanly with non-blank Task names, true Task counts, and summary parity")
    void testMigratedDatabaseReadAndSummaryParity() {
        RoadmapHierarchyResponse coachTree = roadmapService.getCoachRoadmapHierarchy(true);
        assertNotNull(coachTree);
        assertFalse(coachTree.getPhases().isEmpty());

        // V7 invariant: every direct child of every Phase is a named Task
        for (PhaseResponse ph : coachTree.getPhases()) {
            for (TaskResponse task : ph.getTasks()) {
                assertNotNull(task.getName(), "Task " + task.getId() + " name must not be null");
                assertFalse(task.getName().trim().isEmpty(), "Task " + task.getId() + " name must not be blank");
            }
        }

        User user = userRepository.findAll().stream().findFirst().orElseThrow();
        TraineeRoadmapHierarchyResponse traineeTree = roadmapService.getTraineeRoadmapHierarchy(user.getId());
        var directSummary = traineeProgressService.calculateRoadmapProgress(user.getId(), coachTree.getId());

        int sumOfPhaseTasksCount = traineeTree.getPhases().stream()
                .mapToInt(TraineePhaseResponse::getTasksCount)
                .sum();

        assertEquals(sumOfPhaseTasksCount, traineeTree.getProgressSummary().getTotalTasksCount());
        assertEquals(directSummary.getOverallProgressPercentage(),
                traineeTree.getProgressSummary().getOverallProgressPercentage());
        assertEquals(directSummary.getTotalTasksCount(),
                traineeTree.getProgressSummary().getTotalTasksCount());
        assertEquals(directSummary.getCompletedTasksCount(),
                traineeTree.getProgressSummary().getCompletedTasksCount());
    }

    @Test
    @DisplayName("End-to-end 0-subtask, 1-subtask, and N-subtask Tasks, Check Ownership, Guards, and Weighted Rollup on PostgreSQL")
    void testLeafAndContainerWorkflowsAgainstRealDatabase() {
        UUID traineeId = userRepository.findAll().stream().findFirst().orElseThrow().getId();

        // 1. Create check definitions & a fresh test Phase
        CheckDefinitionResponse chk1 = checkDefinitionService.createCheckDefinition(
                CheckDefinitionRequest.builder().name("Step1-IT-Check-1-" + UUID.randomUUID()).build());
        CheckDefinitionResponse chk2 = checkDefinitionService.createCheckDefinition(
                CheckDefinitionRequest.builder().name("Step1-IT-Check-2-" + UUID.randomUUID()).build());

        PhaseResponse phase = phaseService.createPhase(PhaseRequest.builder()
                .name("Step 1 IT Phase")
                .weight(BigDecimal.valueOf(20.00))
                .build());

        // 2. Create 0-subtask Task (weight 40) with 2 direct checks
        TaskResponse directTask = taskService.createTask(TaskRequest.builder()
                .phaseId(phase.getId())
                .name("Direct Ukemi")
                .description("Direct check task")
                .weight(BigDecimal.valueOf(40.00))
                .checkDefinitionIds(List.of(chk1.getId(), chk2.getId()))
                .build());
        assertFalse(directTask.isHasSubtasks());
        assertEquals(2, directTask.getChecks().size());

        // Guard: cannot add Subtask to Task while task-level checks exist
        assertThrows(ConflictException.class, () -> subtaskService.createSubtask(directTask.getId(),
                SubtaskCreateRequest.builder().title("Blocked Subtask").weight(BigDecimal.TEN).build()));

        // Toggle 1 of 2 checks on 0-subtask Task -> 50.00%
        TraineeItemProgressResponse directProg = traineeProgressService.toggleTaskCheckProgress(
                traineeId, directTask.getId(), chk1.getId(), true, false);
        assertEquals(new BigDecimal("50.00"), directProg.getProgressPercentage());

        // Guard: cannot delete Task or its Phase once trainee progress exists
        assertThrows(ConflictException.class, () -> taskService.deleteTask(directTask.getId()));
        assertThrows(ConflictException.class, () -> phaseService.deletePhase(phase.getId()));

        // 3. Create multi-subtask Task (weight 40) with 2 Subtasks (1 with check, 1 zero-check)
        TaskResponse multiSubTask = taskService.createTask(TaskRequest.builder()
                .phaseId(phase.getId())
                .name("Ikkyo Group")
                .weight(BigDecimal.valueOf(40.00))
                .build());

        SubtaskResponse sub1 = subtaskService.createSubtask(multiSubTask.getId(), SubtaskCreateRequest.builder()
                .title("Omote")
                .weight(BigDecimal.valueOf(25.00))
                .isMain(true)
                .checkDefinitionIds(List.of(chk1.getId()))
                .build());
        SubtaskResponse sub2 = subtaskService.createSubtask(multiSubTask.getId(), SubtaskCreateRequest.builder()
                .title("Ura Zero Checks")
                .weight(BigDecimal.valueOf(75.00))
                .build());
        assertTrue(sub1.isMain());
        assertFalse(sub2.isMain());

        // Guard: cannot update Task to blank name even when it has subtasks
        assertThrows(BusinessRuleException.class, () -> taskService.updateTask(multiSubTask.getId(), TaskRequest.builder()
                .phaseId(phase.getId())
                .name("   ")
                .weight(BigDecimal.valueOf(40.00))
                .build()));

        // Guard: cannot assign checks directly to Task that has subtasks
        assertThrows(BusinessRuleException.class, () -> taskService.updateTask(multiSubTask.getId(), TaskRequest.builder()
                .phaseId(phase.getId())
                .name("Ikkyo Group")
                .weight(BigDecimal.valueOf(40.00))
                .checkDefinitionIds(List.of(chk2.getId()))
                .build()));

        // Guard: cannot toggle check directly on Task that has subtasks
        assertThrows(BusinessRuleException.class, () -> traineeProgressService.toggleTaskCheckProgress(
                traineeId, multiSubTask.getId(), chk1.getId(), true, false));

        // Complete Subtask 1 -> Task = 100.00% (Subtask 2 has 0 checks -> excluded from Task denom)
        TraineeItemProgressResponse subProg = traineeProgressService.toggleSubtaskCheckProgress(
                traineeId, sub1.getId(), chk1.getId(), true, false);
        assertEquals(new BigDecimal("100.00"), subProg.getProgressPercentage());

        // Guard: cannot delete Subtask with progress
        assertThrows(ConflictException.class, () -> subtaskService.deleteSubtask(sub1.getId()));

        // 4. Create 1-subtask Task (weight 20) — remains a Task with hasSubtasks=true and 1 Subtask
        TaskResponse singleSubTask = taskService.createTask(TaskRequest.builder()
                .phaseId(phase.getId())
                .name("Single-Subtask Kote Gaeshi")
                .weight(BigDecimal.valueOf(20.00))
                .build());
        SubtaskResponse loneSub = subtaskService.createSubtask(singleSubTask.getId(), SubtaskCreateRequest.builder()
                .title("Basic Form")
                .weight(BigDecimal.TEN)
                .checkDefinitionIds(List.of(chk1.getId()))
                .build());

        // Verify Phase weighted rollup: (40 * 0.50 + 40 * 1.00 + 20 * 0.00) / (40 + 40 + 20) = 60.00%
        TraineeRoadmapHierarchyResponse hierarchy = roadmapService.getTraineeRoadmapHierarchy(traineeId);
        TraineePhaseResponse itPhase = hierarchy.getPhases().stream()
                .filter(p -> p.getId().equals(phase.getId()))
                .findFirst()
                .orElseThrow();

        assertEquals(new BigDecimal("60.00"), itPhase.getProgressPercentage());
        assertEquals(3, itPhase.getTasksCount());

        TraineeTaskResponse tDirect = itPhase.getTasks().stream().filter(t -> t.getId().equals(directTask.getId())).findFirst().orElseThrow();
        TraineeTaskResponse tMulti = itPhase.getTasks().stream().filter(t -> t.getId().equals(multiSubTask.getId())).findFirst().orElseThrow();
        TraineeTaskResponse tSingle = itPhase.getTasks().stream().filter(t -> t.getId().equals(singleSubTask.getId())).findFirst().orElseThrow();

        assertFalse(tDirect.isHasSubtasks());
        assertEquals(new BigDecimal("50.00"), tDirect.getProgressPercentage());
        assertTrue(tMulti.isHasSubtasks());
        assertEquals(new BigDecimal("100.00"), tMulti.getProgressPercentage());
        assertTrue(tSingle.isHasSubtasks());
        assertEquals(1, tSingle.getSubtasks().size());
        assertEquals("Single-Subtask Kote Gaeshi", tSingle.getName());

        // 5. Delete the sole subtask of singleSubTask (no progress) -> Task survives with hasSubtasks=false & accepts direct checks
        subtaskService.deleteSubtask(loneSub.getId());
        TaskResponse revertedToDirect = taskService.updateTask(singleSubTask.getId(), TaskRequest.builder()
                .phaseId(phase.getId())
                .name("Single-Subtask Kote Gaeshi")
                .weight(BigDecimal.valueOf(20.00))
                .checkDefinitionIds(List.of(chk2.getId()))
                .build());
        assertFalse(revertedToDirect.isHasSubtasks());
        assertEquals(1, revertedToDirect.getChecks().size());
    }
}
