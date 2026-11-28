package com.aikichun.domain.roadmap.service;

import com.aikichun.common.exception.BusinessRuleException;
import com.aikichun.common.exception.ConflictException;
import com.aikichun.domain.check.entity.CheckDefinition;
import com.aikichun.domain.check.repository.CheckAssignmentRepository;
import com.aikichun.domain.check.repository.CheckDefinitionRepository;
import com.aikichun.domain.check.service.CheckDefinitionService;
import com.aikichun.domain.progress.repository.TraineeCheckProgressRepository;
import com.aikichun.domain.progress.repository.TraineeTaskProgressRepository;
import com.aikichun.domain.roadmap.dto.LevelReorderRequest;
import com.aikichun.domain.roadmap.dto.LevelRequest;
import com.aikichun.domain.roadmap.dto.LevelResponse;
import com.aikichun.domain.roadmap.dto.PhaseRequest;
import com.aikichun.domain.roadmap.dto.PhaseResponse;
import com.aikichun.domain.roadmap.dto.SubtaskCreateRequest;
import com.aikichun.domain.roadmap.dto.SubtaskMoveRequest;
import com.aikichun.domain.roadmap.dto.SubtaskResponse;
import com.aikichun.domain.roadmap.dto.TaskRequest;
import com.aikichun.domain.roadmap.dto.TaskResponse;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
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
    @Mock private LevelRepository levelRepository;
    @Mock private PhaseRepository phaseRepository;
    @Mock private TaskRepository taskRepository;
    @Mock private SubtaskRepository subtaskRepository;
    @Mock private PriorityTaskService priorityTaskService;
    @Mock private CheckAssignmentRepository checkAssignmentRepository;
    @Mock private CheckDefinitionRepository checkDefinitionRepository;
    @Mock private TraineeCheckProgressRepository traineeCheckProgressRepository;
    @Mock private TraineeTaskProgressRepository traineeTaskProgressRepository;

    private LevelService levelService;
    private PhaseService phaseService;
    private TaskService taskService;
    private SubtaskService subtaskService;
    private CheckDefinitionService checkDefinitionService;

    private Roadmap roadmap;
    private Level level;
    private Phase phase;
    private Task sampleTask;
    private Subtask sampleSubtask;

    @BeforeEach
    void setUp() {
        levelService = new LevelService(
                levelRepository, roadmapRepository, phaseRepository, taskRepository, subtaskRepository,
                traineeCheckProgressRepository, traineeTaskProgressRepository);
        phaseService = new PhaseService(
                phaseRepository, levelService, taskRepository, subtaskRepository,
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

        level = Level.builder().roadmap(roadmap).name("Level 1").position(1).weight(BigDecimal.TEN).build();
        level.setId(5L);

        phase = Phase.builder().level(level).name("Phase 1").position(1).weight(BigDecimal.TEN).build();
        phase.setId(10L);

        sampleTask = Task.builder()
                .phase(phase)
                .code("T-01")
                .name("Leaf Task")
                .description("Original description")
                .link("https://example.com/orig")
                .position(1)
                .weight(BigDecimal.valueOf(15.00))
                .active(true)
                .build();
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
    @DisplayName("Adding first Subtask to a 0-subtask Task preserves Task info as Main Subtask #1, migrates checks/progress, and creates new Subtask #2")
    void testCreateFirstSubtaskConvertsTaskToMainSubtaskAndMigratesHistory() {
        when(taskRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(sampleTask));
        when(subtaskRepository.existsByTaskId(100L)).thenReturn(false);
        when(subtaskRepository.saveAndFlush(any(Subtask.class))).thenAnswer(inv -> {
            Subtask s = inv.getArgument(0);
            s.setId(1999L);
            return s;
        });
        when(subtaskRepository.save(any(Subtask.class))).thenAnswer(inv -> {
            Subtask s = inv.getArgument(0);
            s.setId(2000L);
            return s;
        });
        when(checkAssignmentRepository.findBySubtaskIdWithDefinition(2000L)).thenReturn(List.of());

        SubtaskCreateRequest req = SubtaskCreateRequest.builder()
                .code("S-02")
                .title("New Variation")
                .weight(BigDecimal.valueOf(5.00))
                .isMain(true)
                .build();
        SubtaskResponse created = subtaskService.createSubtask(100L, req);

        ArgumentCaptor<Subtask> mainCaptor = ArgumentCaptor.forClass(Subtask.class);
        verify(subtaskRepository).saveAndFlush(mainCaptor.capture());
        Subtask preservedMain = mainCaptor.getValue();

        assertEquals("T-01", preservedMain.getCode());
        assertEquals("Leaf Task", preservedMain.getTitle());
        assertEquals("Original description", preservedMain.getDescription());
        assertEquals("https://example.com/orig", preservedMain.getLink());
        assertEquals(BigDecimal.valueOf(15.00), preservedMain.getWeight());
        assertEquals(1, preservedMain.getPosition());
        assertTrue(preservedMain.isMain());
        assertTrue(preservedMain.isActive());

        verify(checkAssignmentRepository).migrateTaskAssignmentsToSubtask(100L, preservedMain);
        verify(traineeCheckProgressRepository).migrateTaskProgressToSubtask(100L, preservedMain);
        verify(traineeTaskProgressRepository).migrateTaskProgressToSubtask(100L, preservedMain);
        verify(subtaskRepository, never()).resetMainSubtaskInTask(100L);

        assertEquals(2000L, created.getId());
        assertEquals("New Variation", created.getTitle());
        assertEquals(2, created.getPosition());
        assertFalse(created.isMain());
    }

    @Test
    @DisplayName("Adding a Subtask to a Task that already has Subtasks adds normally without reconversion")
    void testCreateSubtaskOnExistingContainerAddsNormally() {
        when(taskRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(sampleTask));
        when(subtaskRepository.existsByTaskId(100L)).thenReturn(true);
        when(subtaskRepository.findMaxPositionByTaskId(100L)).thenReturn(2);
        when(subtaskRepository.save(any(Subtask.class))).thenAnswer(inv -> {
            Subtask s = inv.getArgument(0);
            s.setId(2001L);
            return s;
        });
        when(checkAssignmentRepository.findBySubtaskIdWithDefinition(2001L)).thenReturn(List.of());

        SubtaskCreateRequest req = SubtaskCreateRequest.builder()
                .title("Third Variation")
                .weight(BigDecimal.TEN)
                .isMain(true)
                .build();
        SubtaskResponse created = subtaskService.createSubtask(100L, req);

        verify(subtaskRepository, never()).saveAndFlush(any());
        verify(checkAssignmentRepository, never()).migrateTaskAssignmentsToSubtask(any(), any());
        verify(subtaskRepository).resetMainSubtaskInTask(100L);
        assertEquals(3, created.getPosition());
        assertTrue(created.isMain());
    }

    @Test
    @DisplayName("Moving a Subtask into a 0-subtask target Task converts target into Main Subtask #1 and places moved Subtask at #2")
    void testMoveSubtaskAcrossTasksConvertsEmptyTargetAndResetsIsMain() {
        Task targetTask = Task.builder().phase(phase).code("T-02").name("Target").position(2).weight(BigDecimal.TEN).active(true).build();
        targetTask.setId(200L);

        when(subtaskRepository.findById(1000L)).thenReturn(Optional.of(sampleSubtask));
        when(taskRepository.findByIdForUpdate(200L)).thenReturn(Optional.of(targetTask));
        when(subtaskRepository.existsByTaskId(200L)).thenReturn(false);
        when(subtaskRepository.saveAndFlush(any(Subtask.class))).thenAnswer(inv -> {
            Subtask s = inv.getArgument(0);
            s.setId(2999L);
            return s;
        });
        when(subtaskRepository.save(any(Subtask.class))).thenAnswer(inv -> inv.getArgument(0));
        when(checkAssignmentRepository.findBySubtaskIdWithDefinition(1000L)).thenReturn(List.of());

        SubtaskResponse moved = subtaskService.moveSubtask(1000L, SubtaskMoveRequest.builder().targetTaskId(200L).build());

        ArgumentCaptor<Subtask> mainCaptor = ArgumentCaptor.forClass(Subtask.class);
        verify(subtaskRepository).saveAndFlush(mainCaptor.capture());
        assertEquals("Target", mainCaptor.getValue().getTitle());
        assertTrue(mainCaptor.getValue().isMain());
        assertEquals(1, mainCaptor.getValue().getPosition());
        verify(checkAssignmentRepository).migrateTaskAssignmentsToSubtask(200L, mainCaptor.getValue());
        verify(traineeCheckProgressRepository).migrateTaskProgressToSubtask(200L, mainCaptor.getValue());

        assertEquals(200L, moved.getTaskId());
        assertEquals(2, moved.getPosition());
        assertFalse(moved.isMain());
    }

    @Test
    @DisplayName("Should reject physical DELETE on Subtask, Task, Phase, Level, and CheckDefinition when trainee progress exists")
    void testDeleteGuardsAcrossAllLayers() {
        // Subtask guard
        when(subtaskRepository.findById(1000L)).thenReturn(Optional.of(sampleSubtask));
        when(traineeCheckProgressRepository.existsBySubtaskId(1000L)).thenReturn(true);
        assertThrows(ConflictException.class, () -> subtaskService.deleteSubtask(1000L));
        verify(subtaskRepository, never()).delete(any());

        // Task guard
        when(taskRepository.findById(100L)).thenReturn(Optional.of(sampleTask));
        when(traineeCheckProgressRepository.existsByTaskId(100L)).thenReturn(false);
        when(subtaskRepository.findAllIdsByTaskId(100L)).thenReturn(List.of(1000L));
        when(traineeCheckProgressRepository.existsBySubtaskIdIn(List.of(1000L))).thenReturn(true);
        assertThrows(ConflictException.class, () -> taskService.deleteTask(100L));
        verify(taskRepository, never()).delete(any());

        // Phase guard
        when(phaseRepository.findById(10L)).thenReturn(Optional.of(phase));
        when(taskRepository.findAllIdsByPhaseId(10L)).thenReturn(List.of(100L));
        when(subtaskRepository.findAllIdsByPhaseId(10L)).thenReturn(List.of(1000L));
        when(traineeCheckProgressRepository.existsByTaskIdIn(List.of(100L))).thenReturn(true);
        assertThrows(ConflictException.class, () -> phaseService.deletePhase(10L));
        verify(phaseRepository, never()).delete(any());

        // Level guard (subtask progress)
        when(levelRepository.findById(5L)).thenReturn(Optional.of(level));
        when(taskRepository.findAllIdsByLevelId(5L)).thenReturn(List.of(100L));
        when(subtaskRepository.findAllIdsByLevelId(5L)).thenReturn(List.of(1000L));
        when(traineeCheckProgressRepository.existsByTaskIdIn(List.of(100L))).thenReturn(false);
        when(traineeTaskProgressRepository.existsByTaskIdIn(List.of(100L))).thenReturn(false);
        when(traineeCheckProgressRepository.existsBySubtaskIdIn(List.of(1000L))).thenReturn(true);
        assertThrows(ConflictException.class, () -> levelService.deleteLevel(5L));
        verify(levelRepository, never()).delete(any());

        // CheckDefinition guard
        CheckDefinition def = CheckDefinition.builder().name("Posture").build();
        def.setId(5L);
        when(checkDefinitionRepository.findById(5L)).thenReturn(Optional.of(def));
        when(checkAssignmentRepository.countByCheckDefinitionId(5L)).thenReturn(0L);
        when(traineeCheckProgressRepository.existsByCheckDefinitionId(5L)).thenReturn(true);
        assertThrows(ConflictException.class, () -> checkDefinitionService.deleteCheckDefinition(5L));
        verify(checkDefinitionRepository, never()).delete(any());
    }

    @Test
    @DisplayName("LevelService CRUD, weight validation, and reordering work cleanly")
    void testLevelServiceCrudAndValidation() {
        when(roadmapRepository.findFirstByIsActiveTrue()).thenReturn(Optional.of(roadmap));
        when(levelRepository.findMaxPositionByRoadmapId(1L)).thenReturn(1);
        when(levelRepository.save(any(Level.class))).thenAnswer(inv -> {
            Level l = inv.getArgument(0);
            if (l.getId() == null) l.setId(9L);
            return l;
        });

        LevelResponse created = levelService.createLevel(LevelRequest.builder()
                .name("Level 2")
                .description("Intermediate")
                .weight(BigDecimal.valueOf(25.00))
                .build());
        assertEquals(9L, created.getId());
        assertEquals(2, created.getPosition());
        assertEquals(BigDecimal.valueOf(25.00), created.getWeight());

        assertThrows(IllegalArgumentException.class, () -> levelService.createLevel(
                LevelRequest.builder().name("Bad").weight(BigDecimal.ZERO).build()));

        when(levelRepository.findById(5L)).thenReturn(Optional.of(level));
        assertThrows(IllegalArgumentException.class, () -> levelService.updateLevelWeight(5L, BigDecimal.ZERO));

        when(levelRepository.findByIdAndRoadmapId(5L, 1L)).thenReturn(Optional.of(level));
        when(levelRepository.findByRoadmapIdOrderByPositionAsc(1L)).thenReturn(List.of(level));
        when(phaseRepository.findAllPhasesWithTasksInRoadmap(1L)).thenReturn(List.of(phase));
        List<LevelResponse> reordered = levelService.reorderLevels(List.of(new LevelReorderRequest(5L, 2)));
        assertEquals(1, reordered.size());
        assertEquals(2, level.getPosition());
    }

    @Test
    @DisplayName("Phase move across Levels succeeds within same Roadmap and rejects across different Roadmaps")
    void testPhaseMoveAcrossLevels() {
        Level targetLevelSameRoadmap = Level.builder().roadmap(roadmap).name("Level 2").position(2).weight(BigDecimal.TEN).build();
        targetLevelSameRoadmap.setId(6L);

        when(phaseRepository.findById(10L)).thenReturn(Optional.of(phase));
        when(levelRepository.findById(6L)).thenReturn(Optional.of(targetLevelSameRoadmap));
        when(phaseRepository.findMaxPositionByLevelId(6L)).thenReturn(2);
        when(phaseRepository.save(any(Phase.class))).thenAnswer(inv -> inv.getArgument(0));

        PhaseResponse moved = phaseService.updatePhase(10L, PhaseRequest.builder()
                .levelId(6L)
                .name("Phase 1 Moved")
                .weight(BigDecimal.TEN)
                .build());
        assertEquals(6L, moved.getLevelId());
        assertEquals(3, moved.getPosition());

        Roadmap otherRoadmap = Roadmap.builder().name("Other").build();
        otherRoadmap.setId(2L);
        Level otherRoadmapLevel = Level.builder().roadmap(otherRoadmap).name("Foreign Level").position(1).weight(BigDecimal.TEN).build();
        otherRoadmapLevel.setId(99L);

        when(levelRepository.findById(99L)).thenReturn(Optional.of(otherRoadmapLevel));
        assertThrows(BusinessRuleException.class, () -> phaseService.updatePhase(10L, PhaseRequest.builder()
                .levelId(99L)
                .name("Invalid Move")
                .weight(BigDecimal.TEN)
                .build()));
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

        when(subtaskRepository.existsByTaskId(100L)).thenReturn(false);
        assertThrows(BusinessRuleException.class, () -> taskService.updateTask(100L, blankReq));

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
        assertEquals("Leaf Task", sampleTask.getName());
    }
}
