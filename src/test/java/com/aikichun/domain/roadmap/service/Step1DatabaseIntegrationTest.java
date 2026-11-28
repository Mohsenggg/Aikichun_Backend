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
import com.aikichun.domain.roadmap.dto.LevelRequest;
import com.aikichun.domain.roadmap.dto.LevelResponse;
import com.aikichun.domain.roadmap.dto.PhaseRequest;
import com.aikichun.domain.roadmap.dto.PhaseResponse;
import com.aikichun.domain.roadmap.dto.RoadmapHierarchyResponse;
import com.aikichun.domain.roadmap.dto.SubtaskCreateRequest;
import com.aikichun.domain.roadmap.dto.SubtaskResponse;
import com.aikichun.domain.roadmap.dto.TaskRequest;
import com.aikichun.domain.roadmap.dto.TaskResponse;
import com.aikichun.domain.roadmap.dto.TraineeLevelResponse;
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
 * Full-stack database integration tests running against PostgreSQL + Flyway V8 + Hibernate ddl-auto=validate.
 * Each test rolls back cleanly via @Transactional so local dev data remains untouched.
 */
@SpringBootTest
@Transactional
class Step1DatabaseIntegrationTest {

    @Autowired private RoadmapService roadmapService;
    @Autowired private LevelService levelService;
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
    @DisplayName("Migrated DB hierarchy (V8) loads cleanly with Level 1, 4 Phases, non-blank Task names, true Task counts, and summary parity")
    void testMigratedDatabaseReadAndSummaryParity() {
        RoadmapHierarchyResponse coachTree = roadmapService.getCoachRoadmapHierarchy(true);
        assertNotNull(coachTree);
        assertFalse(coachTree.getLevels().isEmpty());

        LevelResponse defaultLevel = coachTree.getLevels().get(0);
        assertEquals("Level 1", defaultLevel.getName());
        assertEquals(4, defaultLevel.getPhases().size());

        for (LevelResponse lvl : coachTree.getLevels()) {
            for (PhaseResponse ph : lvl.getPhases()) {
                for (TaskResponse task : ph.getTasks()) {
                    assertNotNull(task.getName(), "Task " + task.getId() + " name must not be null");
                    assertFalse(task.getName().trim().isEmpty(), "Task " + task.getId() + " name must not be blank");
                }
            }
        }

        User user = userRepository.findAll().stream().findFirst().orElseThrow();
        TraineeRoadmapHierarchyResponse traineeTree = roadmapService.getTraineeRoadmapHierarchy(user.getId());
        var directSummary = traineeProgressService.calculateRoadmapProgress(user.getId(), coachTree.getId());

        int sumOfPhaseTasksCount = traineeTree.getLevels().stream()
                .flatMap(l -> l.getPhases().stream())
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

        // 1. Create check definitions, a fresh Level, and a fresh test Phase
        CheckDefinitionResponse chk1 = checkDefinitionService.createCheckDefinition(
                CheckDefinitionRequest.builder().name("Step1-IT-Check-1-" + UUID.randomUUID()).build());
        CheckDefinitionResponse chk2 = checkDefinitionService.createCheckDefinition(
                CheckDefinitionRequest.builder().name("Step1-IT-Check-2-" + UUID.randomUUID()).build());

        LevelResponse level = levelService.createLevel(LevelRequest.builder()
                .name("Step 2 IT Level")
                .weight(BigDecimal.valueOf(50.00))
                .build());

        PhaseResponse phase = phaseService.createPhase(PhaseRequest.builder()
                .levelId(level.getId())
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

        // Guard: cannot delete Task, Phase, or Level once trainee progress exists
        assertThrows(ConflictException.class, () -> taskService.deleteTask(directTask.getId()));
        assertThrows(ConflictException.class, () -> phaseService.deletePhase(phase.getId()));
        assertThrows(ConflictException.class, () -> levelService.deleteLevel(level.getId()));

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

        traineeProgressService.toggleTaskCheckProgress(traineeId, convertibleTask.getId(), chk1.getId(), true, false);
        traineeProgressService.toggleTaskCheckProgress(traineeId, convertibleTask.getId(), chk2.getId(), false, false);

        SubtaskResponse newSub = subtaskService.createSubtask(convertibleTask.getId(), SubtaskCreateRequest.builder()
                .code("IT-CONV-B")
                .title("Ikkyo Ura Variation")
                .weight(BigDecimal.valueOf(40.00))
                .isMain(true)
                .checkDefinitionIds(List.of(chk2.getId()))
                .build());
        assertFalse(newSub.isMain());
        assertEquals(2, newSub.getPosition());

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

        SubtaskResponse thirdSub = subtaskService.createSubtask(convertibleTask.getId(), SubtaskCreateRequest.builder()
                .title("Ikkyo Zero-Check Note")
                .weight(BigDecimal.valueOf(20.00))
                .build());
        assertEquals(3, thirdSub.getPosition());
        assertFalse(thirdSub.isMain());

        assertThrows(BusinessRuleException.class, () -> taskService.updateTask(convertibleTask.getId(), TaskRequest.builder()
                .phaseId(phase.getId())
                .name("   ")
                .weight(BigDecimal.valueOf(40.00))
                .build()));

        assertThrows(BusinessRuleException.class, () -> taskService.updateTask(convertibleTask.getId(), TaskRequest.builder()
                .phaseId(phase.getId())
                .name("Ikkyo Fundamental")
                .weight(BigDecimal.valueOf(40.00))
                .checkDefinitionIds(List.of(chk2.getId()))
                .build()));

        assertThrows(BusinessRuleException.class, () -> traineeProgressService.toggleTaskCheckProgress(
                traineeId, convertibleTask.getId(), chk1.getId(), true, false));

        TraineeItemProgressResponse mainProg = traineeProgressService.toggleSubtaskCheckProgress(
                traineeId, preservedMain.getId(), chk2.getId(), true, false);
        assertEquals(2, mainProg.getCompletedChecksCount());
        assertEquals(new BigDecimal("100.00"), mainProg.getProgressPercentage());

        TraineeItemProgressResponse newSubProg = traineeProgressService.toggleSubtaskCheckProgress(
                traineeId, newSub.getId(), chk2.getId(), true, false);
        assertEquals(new BigDecimal("100.00"), newSubProg.getProgressPercentage());

        assertThrows(ConflictException.class, () -> subtaskService.deleteSubtask(preservedMain.getId()));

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
        subtaskService.deleteSubtask(addedSub.getId());

        entityManager.flush();
        entityManager.clear();

        TraineeRoadmapHierarchyResponse hierarchy = roadmapService.getTraineeRoadmapHierarchy(traineeId);
        TraineeLevelResponse itLevel = hierarchy.getLevels().stream()
                .filter(l -> l.getId().equals(level.getId()))
                .findFirst()
                .orElseThrow();
        TraineePhaseResponse itPhase = itLevel.getPhases().stream()
                .filter(p -> p.getId().equals(phase.getId()))
                .findFirst()
                .orElseThrow();

        assertEquals(new BigDecimal("60.00"), itPhase.getProgressPercentage());
        assertEquals(new BigDecimal("60.00"), itLevel.getProgressPercentage());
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
