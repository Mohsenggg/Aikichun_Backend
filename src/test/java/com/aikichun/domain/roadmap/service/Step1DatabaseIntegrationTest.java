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
    @DisplayName("Migrated DB hierarchy loads cleanly for Coach and Trainee with exact summary parity")
    void testMigratedDatabaseReadAndSummaryParity() {
        RoadmapHierarchyResponse coachTree = roadmapService.getCoachRoadmapHierarchy(true);
        assertNotNull(coachTree);
        assertFalse(coachTree.getPhases().isEmpty());

        User user = userRepository.findAll().stream().findFirst().orElseThrow();
        TraineeRoadmapHierarchyResponse traineeTree = roadmapService.getTraineeRoadmapHierarchy(user.getId());
        var directSummary = traineeProgressService.calculateRoadmapProgress(user.getId(), coachTree.getId());

        assertEquals(directSummary.getOverallProgressPercentage(),
                traineeTree.getProgressSummary().getOverallProgressPercentage());
        assertEquals(directSummary.getTotalTasksCount(),
                traineeTree.getProgressSummary().getTotalTasksCount());
        assertEquals(directSummary.getCompletedTasksCount(),
                traineeTree.getProgressSummary().getCompletedTasksCount());
    }

    @Test
    @DisplayName("End-to-end Leaf Task, Container Task, Subtask, Check Ownership, Guards, and Weighted Rollup on PostgreSQL")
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

        // 2. Create Leaf Task (weight 40) with 2 direct checks
        TaskResponse leaf = taskService.createTask(TaskRequest.builder()
                .phaseId(phase.getId())
                .name("Leaf Ukemi")
                .description("Direct leaf check task")
                .weight(BigDecimal.valueOf(40.00))
                .checkDefinitionIds(List.of(chk1.getId(), chk2.getId()))
                .build());
        assertFalse(leaf.isContainer());
        assertEquals(2, leaf.getChecks().size());

        // Guard: cannot add Subtask to Leaf Task while task-level checks exist
        assertThrows(ConflictException.class, () -> subtaskService.createSubtask(leaf.getId(),
                SubtaskCreateRequest.builder().title("Blocked Subtask").weight(BigDecimal.TEN).build()));

        // Toggle 1 of 2 checks on Leaf Task -> 50.00%
        TraineeItemProgressResponse leafProg = traineeProgressService.toggleTaskCheckProgress(
                traineeId, leaf.getId(), chk1.getId(), true, false);
        assertEquals(new BigDecimal("50.00"), leafProg.getProgressPercentage());

        // Guard: cannot delete Leaf Task or its Phase once trainee progress exists
        assertThrows(ConflictException.class, () -> taskService.deleteTask(leaf.getId()));
        assertThrows(ConflictException.class, () -> phaseService.deletePhase(phase.getId()));

        // 3. Create Container Task (weight 60) with 2 Subtasks (1 with check, 1 zero-check)
        TaskResponse container = taskService.createTask(TaskRequest.builder()
                .phaseId(phase.getId())
                .name("Container Ikkyo")
                .weight(BigDecimal.valueOf(60.00))
                .build());

        SubtaskResponse sub1 = subtaskService.createSubtask(container.getId(), SubtaskCreateRequest.builder()
                .title("Omote")
                .weight(BigDecimal.valueOf(25.00))
                .isMain(true)
                .checkDefinitionIds(List.of(chk1.getId()))
                .build());
        SubtaskResponse sub2 = subtaskService.createSubtask(container.getId(), SubtaskCreateRequest.builder()
                .title("Ura Zero Checks")
                .weight(BigDecimal.valueOf(75.00))
                .build());
        assertTrue(sub1.isMain());
        assertFalse(sub2.isMain());

        // Guard: cannot assign checks directly to Container Task
        assertThrows(BusinessRuleException.class, () -> taskService.updateTask(container.getId(), TaskRequest.builder()
                .phaseId(phase.getId())
                .name("Container Ikkyo")
                .weight(BigDecimal.valueOf(60.00))
                .checkDefinitionIds(List.of(chk2.getId()))
                .build()));

        // Guard: cannot toggle check directly on Container Task
        assertThrows(BusinessRuleException.class, () -> traineeProgressService.toggleTaskCheckProgress(
                traineeId, container.getId(), chk1.getId(), true, false));

        // Complete Subtask 1 -> Container Task = 100.00% (Subtask 2 has 0 checks -> excluded from Container denom)
        TraineeItemProgressResponse subProg = traineeProgressService.toggleSubtaskCheckProgress(
                traineeId, sub1.getId(), chk1.getId(), true, false);
        assertEquals(new BigDecimal("100.00"), subProg.getProgressPercentage());

        // Guard: cannot delete Subtask with progress
        assertThrows(ConflictException.class, () -> subtaskService.deleteSubtask(sub1.getId()));

        // 4. Verify Phase weighted rollup: (40 * 0.50 + 60 * 1.00) / (40 + 60) = 80.00%
        TraineeRoadmapHierarchyResponse hierarchy = roadmapService.getTraineeRoadmapHierarchy(traineeId);
        TraineePhaseResponse itPhase = hierarchy.getPhases().stream()
                .filter(p -> p.getId().equals(phase.getId()))
                .findFirst()
                .orElseThrow();

        assertEquals(new BigDecimal("80.00"), itPhase.getProgressPercentage());
        assertEquals(2, itPhase.getTasksCount());

        TraineeTaskResponse tLeaf = itPhase.getTasks().stream().filter(t -> t.getId().equals(leaf.getId())).findFirst().orElseThrow();
        TraineeTaskResponse tCont = itPhase.getTasks().stream().filter(t -> t.getId().equals(container.getId())).findFirst().orElseThrow();
        assertFalse(tLeaf.isContainer());
        assertEquals(new BigDecimal("50.00"), tLeaf.getProgressPercentage());
        assertTrue(tCont.isContainer());
        assertEquals(new BigDecimal("100.00"), tCont.getProgressPercentage());
    }
}
