package com.aikichun.domain.roadmap.service;

import com.aikichun.common.exception.BusinessRuleException;
import com.aikichun.common.exception.ConflictException;
import com.aikichun.domain.check.dto.CheckDefinitionRequest;
import com.aikichun.domain.check.dto.CheckDefinitionResponse;
import com.aikichun.domain.check.repository.CheckAssignmentRepository;
import com.aikichun.domain.check.service.CheckDefinitionService;
import com.aikichun.domain.progress.dto.TraineeItemProgressResponse;
import com.aikichun.domain.progress.repository.TraineeCheckProgressRepository;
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
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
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
    @Autowired private CheckAssignmentRepository checkAssignmentRepository;
    @Autowired private TraineeCheckProgressRepository traineeCheckProgressRepository;
    @Autowired private TraineeProgressService traineeProgressService;
    @Autowired private UserRepository userRepository;
    @PersistenceContext private EntityManager entityManager;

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
    @DisplayName("End-to-end 0-subtask Task conversion to Main Subtask + new Subtask, progress preservation, and weighted rollup on PostgreSQL")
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

        // 2. Create 0-subtask Task (weight 40) with 2 direct checks & record trainee progress
        TaskResponse directTask = taskService.createTask(TaskRequest.builder()
                .phaseId(phase.getId())
                .code("IT-DIR-1")
                .name("Direct Ukemi")
                .description("Direct check task")
                .link("https://example.com/ukemi")
                .weight(BigDecimal.valueOf(40.00))
                .checkDefinitionIds(List.of(chk1.getId(), chk2.getId()))
                .build());
        assertFalse(directTask.isHasSubtasks());
        assertEquals(2, directTask.getChecks().size());

        // Toggle 1 of 2 checks on 0-subtask Task -> 50.00%
        TraineeItemProgressResponse directProg = traineeProgressService.toggleTaskCheckProgress(
                traineeId, directTask.getId(), chk1.getId(), true, false);
        assertEquals(new BigDecimal("50.00"), directProg.getProgressPercentage());

        // Guard: cannot delete Task or its Phase once trainee progress exists
        assertThrows(ConflictException.class, () -> taskService.deleteTask(directTask.getId()));
        assertThrows(ConflictException.class, () -> phaseService.deletePhase(phase.getId()));

        // 3. Create a second 0-subtask Task (weight 40) with checks + completed progress, then convert via createSubtask
        TaskResponse convertibleTask = taskService.createTask(TaskRequest.builder()
                .phaseId(phase.getId())
                .code("IT-CONV-1")
                .name("Ikkyo Fundamental")
                .description("Original Ikkyo criteria")
                .link("https://example.com/ikkyo")
                .weight(BigDecimal.valueOf(40.00))
                .checkDefinitionIds(List.of(chk1.getId(), chk2.getId()))
                .build());

        // Record completed=true on chk1 and completed=false on chk2 before conversion
        traineeProgressService.toggleTaskCheckProgress(traineeId, convertibleTask.getId(), chk1.getId(), true, false);
        traineeProgressService.toggleTaskCheckProgress(traineeId, convertibleTask.getId(), chk2.getId(), false, false);

        // Add first Subtask -> triggers conversion: original Task becomes Main Subtask #1, new Subtask becomes #2
        SubtaskResponse newSub = subtaskService.createSubtask(convertibleTask.getId(), SubtaskCreateRequest.builder()
                .code("IT-CONV-B")
                .title("Ikkyo Ura Variation")
                .weight(BigDecimal.valueOf(40.00))
                .isMain(true) // Must be ignored during initial conversion so original Task is Main
                .checkDefinitionIds(List.of(chk2.getId()))
                .build());
        assertFalse(newSub.isMain());
        assertEquals(2, newSub.getPosition());

        // Verify hydrated Task immediately has 2 Subtasks (Main #1 + New #2) and zero direct checks/progress
        TaskResponse converted = taskService.getTask(convertibleTask.getId());
        assertTrue(converted.isHasSubtasks());
        assertTrue(converted.getChecks().isEmpty());
        assertEquals(2, converted.getSubtasks().size());

        SubtaskResponse preservedMain = converted.getSubtasks().get(0);
        assertTrue(preservedMain.isMain());
        assertEquals(1, preservedMain.getPosition());
        assertEquals("IT-CONV-1", preservedMain.getCode());
        assertEquals("Ikkyo Fundamental", preservedMain.getTitle());
        assertEquals("Original Ikkyo criteria", preservedMain.getDescription());
        assertEquals("https://example.com/ikkyo", preservedMain.getLink());
        assertEquals(0, new BigDecimal("40.00").compareTo(preservedMain.getWeight()));
        assertEquals(2, preservedMain.getChecks().size());

        assertFalse(checkAssignmentRepository.existsByTaskId(convertibleTask.getId()));
        assertFalse(traineeCheckProgressRepository.existsByTaskId(convertibleTask.getId()));

        // Add a 3rd Subtask (0 checks) -> adds normally without reconversion
        SubtaskResponse thirdSub = subtaskService.createSubtask(convertibleTask.getId(), SubtaskCreateRequest.builder()
                .title("Ikkyo Zero-Check Note")
                .weight(BigDecimal.valueOf(20.00))
                .build());
        assertEquals(3, thirdSub.getPosition());
        assertFalse(thirdSub.isMain());

        // Guard: cannot update Task to blank name even when it has subtasks
        assertThrows(BusinessRuleException.class, () -> taskService.updateTask(convertibleTask.getId(), TaskRequest.builder()
                .phaseId(phase.getId())
                .name("   ")
                .weight(BigDecimal.valueOf(40.00))
                .build()));

        // Guard: cannot assign checks directly to Task that has subtasks
        assertThrows(BusinessRuleException.class, () -> taskService.updateTask(convertibleTask.getId(), TaskRequest.builder()
                .phaseId(phase.getId())
                .name("Ikkyo Fundamental")
                .weight(BigDecimal.valueOf(40.00))
                .checkDefinitionIds(List.of(chk2.getId()))
                .build()));

        // Guard: cannot toggle check directly on Task that has subtasks
        assertThrows(BusinessRuleException.class, () -> traineeProgressService.toggleTaskCheckProgress(
                traineeId, convertibleTask.getId(), chk1.getId(), true, false));

        // Complete chk2 on preservedMain (now 2/2 = 100%) and chk2 on newSub (now 1/1 = 100%); thirdSub has 0 checks (excluded)
        TraineeItemProgressResponse mainProg = traineeProgressService.toggleSubtaskCheckProgress(
                traineeId, preservedMain.getId(), chk2.getId(), true, false);
        assertEquals(2, mainProg.getCompletedChecksCount());
        assertEquals(new BigDecimal("100.00"), mainProg.getProgressPercentage());

        TraineeItemProgressResponse newSubProg = traineeProgressService.toggleSubtaskCheckProgress(
                traineeId, newSub.getId(), chk2.getId(), true, false);
        assertEquals(new BigDecimal("100.00"), newSubProg.getProgressPercentage());

        // Guard: cannot delete preservedMain now that it holds trainee progress
        assertThrows(ConflictException.class, () -> subtaskService.deleteSubtask(preservedMain.getId()));

        // 4. Create a 3rd Task (weight 20), convert it (2 subtasks), delete 1 subtask -> 1-subtask Task remains hasSubtasks=true
        TaskResponse singleSubTask = taskService.createTask(TaskRequest.builder()
                .phaseId(phase.getId())
                .name("Single-Subtask Kote Gaeshi")
                .weight(BigDecimal.valueOf(20.00))
                .build());
        SubtaskResponse addedSub = subtaskService.createSubtask(singleSubTask.getId(), SubtaskCreateRequest.builder()
                .title("Variation")
                .weight(BigDecimal.TEN)
                .checkDefinitionIds(List.of(chk1.getId()))
                .build());
        TaskResponse afterConvert = taskService.getTask(singleSubTask.getId());
        assertEquals(2, afterConvert.getSubtasks().size());
        SubtaskResponse autoMainSub = afterConvert.getSubtasks().get(0);
        assertTrue(autoMainSub.isMain());
        // Delete the extra subtask so exactly 1 subtask remains
        subtaskService.deleteSubtask(addedSub.getId());

        // Flush & clear L1 cache to simulate fresh HTTP transaction before reading Trainee hierarchy
        entityManager.flush();
        entityManager.clear();

        // Verify Phase weighted rollup: (40 * 0.50 + 40 * 1.00 + 20 * 0.00) / (40 + 40 + 20) = 60.00%
        TraineeRoadmapHierarchyResponse hierarchy = roadmapService.getTraineeRoadmapHierarchy(traineeId);
        TraineePhaseResponse itPhase = hierarchy.getPhases().stream()
                .filter(p -> p.getId().equals(phase.getId()))
                .findFirst()
                .orElseThrow();

        assertEquals(new BigDecimal("60.00"), itPhase.getProgressPercentage());
        assertEquals(3, itPhase.getTasksCount());

        TraineeTaskResponse tDirect = itPhase.getTasks().stream().filter(t -> t.getId().equals(directTask.getId())).findFirst().orElseThrow();
        TraineeTaskResponse tConverted = itPhase.getTasks().stream().filter(t -> t.getId().equals(convertibleTask.getId())).findFirst().orElseThrow();
        TraineeTaskResponse tSingle = itPhase.getTasks().stream().filter(t -> t.getId().equals(singleSubTask.getId())).findFirst().orElseThrow();

        assertFalse(tDirect.isHasSubtasks());
        assertEquals(new BigDecimal("50.00"), tDirect.getProgressPercentage());
        assertTrue(tConverted.isHasSubtasks());
        assertEquals(3, tConverted.getSubtasks().size());
        assertTrue(tConverted.getSubtasks().get(0).isMain());
        assertEquals(new BigDecimal("100.00"), tConverted.getProgressPercentage());
        assertTrue(tSingle.isHasSubtasks());
        assertEquals(1, tSingle.getSubtasks().size());
        assertEquals("Single-Subtask Kote Gaeshi", tSingle.getName());

        // 5. Delete the last remaining subtask of singleSubTask (no progress) -> Task survives with hasSubtasks=false & accepts direct checks
        subtaskService.deleteSubtask(autoMainSub.getId());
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
