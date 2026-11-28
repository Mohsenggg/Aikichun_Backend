package com.aikichun.domain.progress.service;

import com.aikichun.common.exception.BusinessRuleException;
import com.aikichun.domain.check.entity.CheckAssignment;
import com.aikichun.domain.check.entity.CheckDefinition;
import com.aikichun.domain.check.repository.CheckAssignmentRepository;
import com.aikichun.domain.check.repository.CheckDefinitionRepository;
import com.aikichun.domain.progress.dto.TraineeRoadmapProgressResponse;
import com.aikichun.domain.progress.entity.TraineeCheckProgress;
import com.aikichun.domain.progress.repository.TraineeCheckProgressRepository;
import com.aikichun.domain.progress.repository.TraineeTaskProgressRepository;
import com.aikichun.domain.roadmap.dto.TraineeLevelResponse;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProgressAndRoadmapBusinessRulesTest {

        @Mock
        private TraineeTaskProgressRepository legacyProgressRepository;

        @Mock
        private TraineeCheckProgressRepository traineeCheckProgressRepository;

        @Mock
        private CheckAssignmentRepository checkAssignmentRepository;

        @Mock
        private CheckDefinitionRepository checkDefinitionRepository;

        @Mock
        private RoadmapRepository roadmapRepository;

        @Mock
        private LevelRepository levelRepository;

        @Mock
        private PhaseRepository phaseRepository;

        @Mock
        private TaskRepository taskRepository;

        @Mock
        private SubtaskRepository subtaskRepository;

        @InjectMocks
        private TraineeProgressService progressService;

        private final UUID traineeId = UUID.randomUUID();

        private Roadmap roadmap;
        private Level level;
        private Phase phase;
        private Task containerTask;
        private Subtask subA;
        private Subtask subB;
        private Subtask subC;

        @BeforeEach
        void setUp() {
                roadmap = Roadmap.builder().name("Core Curriculum").isActive(true).accessMode(AccessMode.OPEN).build();
                roadmap.setId(1L);

                level = Level.builder().roadmap(roadmap).name("Level 1").weight(BigDecimal.valueOf(10.00)).position(1)
                                .build();
                level.setId(1L);

                phase = Phase.builder().level(level).name("Phase 1").weight(BigDecimal.valueOf(10.00)).position(1)
                                .build();
                phase.setId(1L);

                containerTask = Task.builder().phase(phase).name("Basic Configuration")
                                .weight(BigDecimal.valueOf(10.00)).position(1).active(true).build();
                containerTask.setId(10L);

                subA = Subtask.builder().task(containerTask).code("S-01").title("Subtask A")
                                .weight(BigDecimal.valueOf(20.00)).position(1).isMain(false).active(true).build();
                subA.setId(101L);

                subB = Subtask.builder().task(containerTask).code("S-02").title("Subtask B")
                                .weight(BigDecimal.valueOf(30.00)).position(2).isMain(true).active(true).build();
                subB.setId(102L);

                subC = Subtask.builder().task(containerTask).code("S-03").title("Subtask C")
                                .weight(BigDecimal.valueOf(50.00)).position(3).isMain(false).active(true).build();
                subC.setId(103L);

                containerTask.setSubtasks(new ArrayList<>(List.of(subA, subB, subC)));
                phase.setTasks(new ArrayList<>(List.of(containerTask)));
                level.setPhases(new ArrayList<>(List.of(phase)));
                roadmap.setLevels(new ArrayList<>(List.of(level)));
        }

        @Test
        @DisplayName("Should dynamically calculate weighted roadmap progress for Container Task subtasks")
        void testWeightedRoadmapProgressCalculation() {
                CheckDefinition def1 = buildCheckDef(1L, "Check 1");
                CheckDefinition def2 = buildCheckDef(2L, "Check 2");
                CheckDefinition def3 = buildCheckDef(3L, "Check 3");
                CheckDefinition def4 = buildCheckDef(4L, "Check 4");

                List<CheckAssignment> assignments = List.of(
                                subtaskAssign(subA, def1), subtaskAssign(subA, def2), subtaskAssign(subA, def3),
                                subtaskAssign(subA, def4),
                                subtaskAssign(subB, def1), subtaskAssign(subB, def2), subtaskAssign(subB, def3),
                                subtaskAssign(subB, def4),
                                subtaskAssign(subC, def1), subtaskAssign(subC, def2), subtaskAssign(subC, def3),
                                subtaskAssign(subC, def4));

                List<TraineeCheckProgress> progresses = List.of(
                                subtaskProg(subA, def1, true), subtaskProg(subA, def2, true),
                                subtaskProg(subA, def3, true), subtaskProg(subA, def4, true),
                                subtaskProg(subB, def1, true), subtaskProg(subB, def2, true));

                when(levelRepository.findAllLevelsWithPhasesInRoadmap(1L)).thenReturn(List.of(level));
                when(phaseRepository.findAllPhasesWithTasksInRoadmap(1L)).thenReturn(List.of(phase));
                when(checkAssignmentRepository.findBySubtaskIdInWithDefinition(anyCollection()))
                                .thenReturn(assignments);
                when(traineeCheckProgressRepository.findByTraineeIdAndSubtaskIdInWithDefinition(eq(traineeId),
                                anyCollection()))
                                .thenReturn(progresses);

                // 20*(4/4) + 30*(2/4) + 50*(0/4) = 35 / 100 = 35.00%
                TraineeRoadmapProgressResponse response = progressService.calculateRoadmapProgress(traineeId, 1L);

                assertEquals(new BigDecimal("35.00"), response.getOverallProgressPercentage());
                assertEquals(new BigDecimal("10.00"), response.getTotalCurriculumWeight());
                assertEquals(new BigDecimal("3.50"), response.getEarnedWeightedPoints());
                assertEquals(1, response.getTotalTasksCount());
                assertEquals(0, response.getCompletedTasksCount());
                assertEquals(1, response.getInProgressTasksCount());
        }

        @Test
        @DisplayName("Adding a new subtask automatically normalizes denominator without modifying trainee records")
        void testRoadmapEvolutionWithNewSubtask() {
                CheckDefinition def1 = buildCheckDef(1L, "Check 1");

                Subtask subD = Subtask.builder().task(containerTask).code("S-04").title("Subtask D")
                                .weight(BigDecimal.valueOf(20.00)).position(4).isMain(false).active(true).build();
                subD.setId(104L);
                containerTask.setSubtasks(new ArrayList<>(List.of(subA, subB, subC, subD)));

                when(levelRepository.findAllLevelsWithPhasesInRoadmap(1L)).thenReturn(List.of(level));
                when(phaseRepository.findAllPhasesWithTasksInRoadmap(1L)).thenReturn(List.of(phase));
                when(checkAssignmentRepository.findBySubtaskIdInWithDefinition(anyCollection()))
                                .thenReturn(List.of(subtaskAssign(subA, def1), subtaskAssign(subB, def1),
                                                subtaskAssign(subC, def1), subtaskAssign(subD, def1)));
                when(traineeCheckProgressRepository.findByTraineeIdAndSubtaskIdInWithDefinition(eq(traineeId),
                                anyCollection()))
                                .thenReturn(List.of(subtaskProg(subA, def1, true), subtaskProg(subB, def1, true)));

                // Earned = 50 / 120 = 41.67%
                TraineeRoadmapProgressResponse response = progressService.calculateRoadmapProgress(traineeId, 1L);

                assertEquals(new BigDecimal("41.67"), response.getOverallProgressPercentage());
                assertEquals(new BigDecimal("10.00"), response.getTotalCurriculumWeight());
                assertEquals(new BigDecimal("4.17"), response.getEarnedWeightedPoints());
                assertEquals(1, response.getTotalTasksCount());
                assertEquals(0, response.getCompletedTasksCount());
                assertEquals(1, response.getInProgressTasksCount());
        }

        @Test
        @DisplayName("Subtasks with zero assigned checks are excluded from Task denominator and Task completes when checkable subtasks reach 100%")
        void testZeroCheckSubtaskExclusionFromDenominator() {
                CheckDefinition def1 = buildCheckDef(1L, "Check 1");

                when(levelRepository.findAllLevelsWithPhasesInRoadmap(1L)).thenReturn(List.of(level));
                when(phaseRepository.findAllPhasesWithTasksInRoadmap(1L)).thenReturn(List.of(phase));
                when(checkAssignmentRepository.findBySubtaskIdInWithDefinition(anyCollection()))
                                .thenReturn(List.of(subtaskAssign(subA, def1)));
                when(traineeCheckProgressRepository.findByTraineeIdAndSubtaskIdInWithDefinition(eq(traineeId),
                                anyCollection()))
                                .thenReturn(List.of(subtaskProg(subA, def1, true)));

                TraineeRoadmapProgressResponse response = progressService.calculateRoadmapProgress(traineeId, 1L);

                assertEquals(new BigDecimal("100.00"), response.getOverallProgressPercentage());
                assertEquals(new BigDecimal("10.00"), response.getTotalCurriculumWeight());
                assertEquals(new BigDecimal("10.00"), response.getEarnedWeightedPoints());
                assertEquals(1, response.getTotalTasksCount());
                assertEquals(1, response.getCompletedTasksCount());
                assertEquals(0, response.getInProgressTasksCount());
        }

        @Test
        @DisplayName("Task with exactly 1 Subtask remains a Task with hasSubtasks=true and counts as 1 Task")
        void testSingleSubtaskTaskClassificationAndCounts() {
                CheckDefinition def1 = buildCheckDef(1L, "Form");
                CheckDefinition def2 = buildCheckDef(2L, "Balance");

                containerTask.setSubtasks(new ArrayList<>(List.of(subA)));

                when(levelRepository.findAllLevelsWithPhasesInRoadmap(1L)).thenReturn(List.of(level));
                when(phaseRepository.findAllPhasesWithTasksInRoadmap(1L)).thenReturn(List.of(phase));
                when(checkAssignmentRepository.findBySubtaskIdInWithDefinition(anyCollection()))
                                .thenReturn(List.of(subtaskAssign(subA, def1), subtaskAssign(subA, def2)));
                when(traineeCheckProgressRepository.findByTraineeIdAndSubtaskIdInWithDefinition(eq(traineeId),
                                anyCollection()))
                                .thenReturn(List.of(subtaskProg(subA, def1, true)));

                TraineeRoadmapHierarchyResponse hierarchy = progressService.buildTraineeHierarchy(traineeId, roadmap);
                var taskResp = hierarchy.getLevels().get(0).getPhases().get(0).getTasks().get(0);

                assertTrue(taskResp.isHasSubtasks());
                assertEquals(1, taskResp.getSubtasks().size());
                assertEquals(new BigDecimal("50.00"), taskResp.getProgressPercentage());
                assertEquals(1, hierarchy.getLevels().get(0).getPhases().get(0).getTasksCount());
                assertEquals(1, hierarchy.getProgressSummary().getTotalTasksCount());
                assertEquals(0, hierarchy.getProgressSummary().getCompletedTasksCount());
                assertEquals(1, hierarchy.getProgressSummary().getInProgressTasksCount());
        }

        @Test
        @DisplayName("Pure Leaf Task roadmap (zero subtasks) calculates progress without empty-subtask short-circuit")
        void testPureLeafTaskRoadmap() {
                CheckDefinition def1 = buildCheckDef(1L, "Form");
                CheckDefinition def2 = buildCheckDef(2L, "Speed");

                Task leaf1 = Task.builder().phase(phase).name("Leaf 1").weight(BigDecimal.valueOf(30.00)).position(1)
                                .active(true).build();
                leaf1.setId(201L);
                Task leaf2 = Task.builder().phase(phase).name("Leaf 2").weight(BigDecimal.valueOf(70.00)).position(2)
                                .active(true).build();
                leaf2.setId(202L);
                phase.setTasks(new ArrayList<>(List.of(leaf1, leaf2)));

                when(levelRepository.findAllLevelsWithPhasesInRoadmap(1L)).thenReturn(List.of(level));
                when(phaseRepository.findAllPhasesWithTasksInRoadmap(1L)).thenReturn(List.of(phase));
                when(checkAssignmentRepository.findByTaskIdInWithDefinition(anyCollection()))
                                .thenReturn(List.of(taskAssign(leaf1, def1), taskAssign(leaf1, def2),
                                                taskAssign(leaf2, def1)));
                when(traineeCheckProgressRepository.findByTraineeIdAndTaskIdInWithDefinition(eq(traineeId),
                                anyCollection()))
                                .thenReturn(List.of(taskProg(leaf1, def1, true), taskProg(leaf2, def1, true)));

                // leaf1 = 1/2 = 0.5 -> 30 * 0.5 = 15; leaf2 = 1/1 = 1.0 -> 70 * 1.0 = 70; Phase = 85 / 100 = 85.00%
                TraineeRoadmapProgressResponse response = progressService.calculateRoadmapProgress(traineeId, 1L);

                assertEquals(new BigDecimal("85.00"), response.getOverallProgressPercentage());
                assertEquals(2, response.getTotalTasksCount());
                assertEquals(1, response.getCompletedTasksCount());
                assertEquals(1, response.getInProgressTasksCount());
        }

        @Test
        @DisplayName("Mixed Leaf + Container Tasks + zero-check Leaf Task + inactive Task follow canonical math with zero drift")
        void testMixedLeafAndContainerWithRoundingAndInactiveTask() {
                CheckDefinition def1 = buildCheckDef(1L, "Check 1");
                CheckDefinition def2 = buildCheckDef(2L, "Check 2");
                CheckDefinition def3 = buildCheckDef(3L, "Check 3");

                Subtask onlySub = Subtask.builder().task(containerTask).title("Sub 1").weight(BigDecimal.valueOf(10.00))
                                .position(1).active(true).build();
                onlySub.setId(301L);
                containerTask.setWeight(BigDecimal.valueOf(30.00));
                containerTask.setSubtasks(new ArrayList<>(List.of(onlySub)));

                Task leafTask = Task.builder().phase(phase).name("Leaf 1/3").weight(BigDecimal.valueOf(30.00))
                                .position(2).active(true).build();
                leafTask.setId(202L);

                Task zeroCheckLeaf = Task.builder().phase(phase).name("Zero Check Leaf")
                                .weight(BigDecimal.valueOf(40.00)).position(3).active(true).build();
                zeroCheckLeaf.setId(203L);

                Task inactiveTask = Task.builder().phase(phase).name("Inactive").weight(BigDecimal.valueOf(100.00))
                                .position(4).active(false).build();
                inactiveTask.setId(204L);

                phase.setTasks(new ArrayList<>(List.of(containerTask, leafTask, zeroCheckLeaf, inactiveTask)));

                when(levelRepository.findAllLevelsWithPhasesInRoadmap(1L)).thenReturn(List.of(level));
                when(phaseRepository.findAllPhasesWithTasksInRoadmap(1L)).thenReturn(List.of(phase));
                when(checkAssignmentRepository.findBySubtaskIdInWithDefinition(anyCollection()))
                                .thenReturn(List.of(subtaskAssign(onlySub, def1), subtaskAssign(onlySub, def2),
                                                subtaskAssign(onlySub, def3)));
                when(checkAssignmentRepository.findByTaskIdInWithDefinition(anyCollection()))
                                .thenReturn(List.of(taskAssign(leafTask, def1), taskAssign(leafTask, def2),
                                                taskAssign(leafTask, def3)));
                when(traineeCheckProgressRepository.findByTraineeIdAndSubtaskIdInWithDefinition(eq(traineeId),
                                anyCollection()))
                                .thenReturn(List.of(subtaskProg(onlySub, def1, true)));
                when(traineeCheckProgressRepository.findByTraineeIdAndTaskIdInWithDefinition(eq(traineeId),
                                anyCollection()))
                                .thenReturn(List.of(taskProg(leafTask, def1, true)));

                // Phase denominator = 30 + 30 + 40 = 100 (inactiveTask excluded)
                TraineeRoadmapHierarchyResponse hierarchy = progressService.buildTraineeHierarchy(traineeId, roadmap);
                TraineeRoadmapProgressResponse summary = progressService.calculateRoadmapProgress(traineeId, 1L);

                assertEquals(new BigDecimal("20.00"), hierarchy.getLevels().get(0).getPhases().get(0).getProgressPercentage());
                assertEquals(new BigDecimal("20.00"), hierarchy.getLevels().get(0).getProgressPercentage());
                assertEquals(new BigDecimal("20.00"), hierarchy.getProgressSummary().getOverallProgressPercentage());
                assertEquals(hierarchy.getProgressSummary().getOverallProgressPercentage(),
                                summary.getOverallProgressPercentage());
                assertEquals(3, hierarchy.getLevels().get(0).getPhases().get(0).getTasksCount());
                assertEquals(3, summary.getTotalTasksCount());
                assertEquals(2, summary.getInProgressTasksCount());
        }

        @Test
        @DisplayName("2-Level weighted rollup rolls up Phase -> Level -> Roadmap accurately")
        void testTwoLevelWeightedRollup() {
                CheckDefinition def1 = buildCheckDef(1L, "Form");

                Level level1 = Level.builder().roadmap(roadmap).name("Level 1").weight(BigDecimal.valueOf(40.00))
                                .position(1).build();
                level1.setId(11L);
                Level level2 = Level.builder().roadmap(roadmap).name("Level 2").weight(BigDecimal.valueOf(60.00))
                                .position(2).build();
                level2.setId(12L);

                Phase l1p1 = Phase.builder().level(level1).name("L1 P1").weight(BigDecimal.valueOf(50.00)).position(1).build();
                l1p1.setId(21L);
                Phase l1p2 = Phase.builder().level(level1).name("L1 P2").weight(BigDecimal.valueOf(50.00)).position(2).build();
                l1p2.setId(22L);
                Phase l2p1 = Phase.builder().level(level2).name("L2 P1").weight(BigDecimal.valueOf(100.00)).position(1).build();
                l2p1.setId(23L);

                Task t1 = Task.builder().phase(l1p1).name("T1").weight(BigDecimal.TEN).position(1).active(true).build();
                t1.setId(301L);
                Task t2 = Task.builder().phase(l1p2).name("T2").weight(BigDecimal.TEN).position(1).active(true).build();
                t2.setId(302L);
                Task t3 = Task.builder().phase(l2p1).name("T3").weight(BigDecimal.TEN).position(1).active(true).build();
                t3.setId(303L);

                l1p1.setTasks(new ArrayList<>(List.of(t1)));
                l1p2.setTasks(new ArrayList<>(List.of(t2)));
                l2p1.setTasks(new ArrayList<>(List.of(t3)));
                level1.setPhases(new ArrayList<>(List.of(l1p1, l1p2)));
                level2.setPhases(new ArrayList<>(List.of(l2p1)));

                when(levelRepository.findAllLevelsWithPhasesInRoadmap(1L)).thenReturn(List.of(level1, level2));
                when(phaseRepository.findAllPhasesWithTasksInRoadmap(1L)).thenReturn(List.of(l1p1, l1p2, l2p1));
                when(checkAssignmentRepository.findByTaskIdInWithDefinition(anyCollection()))
                                .thenReturn(List.of(taskAssign(t1, def1), taskAssign(t2, def1), taskAssign(t3, def1)));
                // L1 P1 = 100%, L1 P2 = 0% -> L1 = 50% (weight 40 -> 20 pts)
                // L2 P1 = 100% -> L2 = 100% (weight 60 -> 60 pts)
                // Overall = (20 + 60) / 100 = 80.00%
                when(traineeCheckProgressRepository.findByTraineeIdAndTaskIdInWithDefinition(eq(traineeId), anyCollection()))
                                .thenReturn(List.of(taskProg(t1, def1, true), taskProg(t3, def1, true)));

                TraineeRoadmapHierarchyResponse hierarchy = progressService.buildTraineeHierarchy(traineeId, roadmap);
                assertEquals(2, hierarchy.getLevels().size());
                TraineeLevelResponse respL1 = hierarchy.getLevels().get(0);
                TraineeLevelResponse respL2 = hierarchy.getLevels().get(1);

                assertEquals(new BigDecimal("50.00"), respL1.getProgressPercentage());
                assertEquals(new BigDecimal("40.00"), respL1.getPercentageOfRoadmap());
                assertEquals(2, respL1.getPhasesCount());
                assertEquals(2, respL1.getTasksCount());

                assertEquals(new BigDecimal("100.00"), respL2.getProgressPercentage());
                assertEquals(new BigDecimal("60.00"), respL2.getPercentageOfRoadmap());
                assertEquals(new BigDecimal("80.00"), hierarchy.getProgressSummary().getOverallProgressPercentage());
                assertEquals(new BigDecimal("100.00"), hierarchy.getProgressSummary().getTotalCurriculumWeight());
                assertEquals(new BigDecimal("80.00"), hierarchy.getProgressSummary().getEarnedWeightedPoints());
                assertEquals(11L, hierarchy.getActiveLevelId());
                assertEquals(22L, hierarchy.getActivePhaseId());
        }

        @Test
        @DisplayName("Cross-Level PROGRESSIVE locking unlocks Level 2 Phase 1 when Level 1 completes, and handles all-100% fallback")
        void testCrossLevelProgressiveLockingAndActiveHint() {
                roadmap.setAccessMode(AccessMode.PROGRESSIVE);
                CheckDefinition def1 = buildCheckDef(1L, "Form");

                Level level1 = Level.builder().roadmap(roadmap).name("Level 1").weight(BigDecimal.valueOf(50.00))
                                .position(1).build();
                level1.setId(11L);
                Level level2 = Level.builder().roadmap(roadmap).name("Level 2").weight(BigDecimal.valueOf(50.00))
                                .position(2).build();
                level2.setId(12L);

                Phase l1p1 = Phase.builder().level(level1).name("L1 P1").weight(BigDecimal.TEN).position(1).build();
                l1p1.setId(21L);
                Phase l1p2 = Phase.builder().level(level1).name("L1 P2").weight(BigDecimal.TEN).position(2).build();
                l1p2.setId(22L);
                Phase l2p1 = Phase.builder().level(level2).name("L2 P1").weight(BigDecimal.TEN).position(1).build();
                l2p1.setId(23L);

                Task t1 = Task.builder().phase(l1p1).name("T1").weight(BigDecimal.TEN).position(1).active(true).build();
                t1.setId(301L);
                Task t2 = Task.builder().phase(l1p2).name("T2").weight(BigDecimal.TEN).position(1).active(true).build();
                t2.setId(302L);
                Task t3 = Task.builder().phase(l2p1).name("T3").weight(BigDecimal.TEN).position(1).active(true).build();
                t3.setId(303L);

                l1p1.setTasks(new ArrayList<>(List.of(t1)));
                l1p2.setTasks(new ArrayList<>(List.of(t2)));
                l2p1.setTasks(new ArrayList<>(List.of(t3)));
                level1.setPhases(new ArrayList<>(List.of(l1p1, l1p2)));
                level2.setPhases(new ArrayList<>(List.of(l2p1)));

                when(levelRepository.findAllLevelsWithPhasesInRoadmap(1L)).thenReturn(List.of(level1, level2));
                when(phaseRepository.findAllPhasesWithTasksInRoadmap(1L)).thenReturn(List.of(l1p1, l1p2, l2p1));
                when(checkAssignmentRepository.findByTaskIdInWithDefinition(anyCollection()))
                                .thenReturn(List.of(taskAssign(t1, def1), taskAssign(t2, def1), taskAssign(t3, def1)));

                // Case A: L1P1 done, L1P2 incomplete -> L1 unlocked (L1P1, L1P2 unlocked), L2 & L2P1 locked
                when(traineeCheckProgressRepository.findByTraineeIdAndTaskIdInWithDefinition(eq(traineeId), anyCollection()))
                                .thenReturn(List.of(taskProg(t1, def1, true)));
                TraineeRoadmapHierarchyResponse stepA = progressService.buildTraineeHierarchy(traineeId, roadmap);
                assertFalse(stepA.getLevels().get(0).isLocked());
                assertFalse(stepA.getLevels().get(0).getPhases().get(1).isLocked());
                assertTrue(stepA.getLevels().get(1).isLocked());
                assertTrue(stepA.getLevels().get(1).getPhases().get(0).isLocked());
                assertEquals(11L, stepA.getActiveLevelId());
                assertEquals(22L, stepA.getActivePhaseId());

                // Case B: L1P1 & L1P2 done -> L2 & L2P1 unlock, activeLevelId advances to 12L
                when(traineeCheckProgressRepository.findByTraineeIdAndTaskIdInWithDefinition(eq(traineeId), anyCollection()))
                                .thenReturn(List.of(taskProg(t1, def1, true), taskProg(t2, def1, true)));
                TraineeRoadmapHierarchyResponse stepB = progressService.buildTraineeHierarchy(traineeId, roadmap);
                assertFalse(stepB.getLevels().get(1).isLocked());
                assertFalse(stepB.getLevels().get(1).getPhases().get(0).isLocked());
                assertEquals(12L, stepB.getActiveLevelId());
                assertEquals(23L, stepB.getActivePhaseId());

                // Case C: All 100% done -> fallback to last Phase of last non-empty Level
                when(traineeCheckProgressRepository.findByTraineeIdAndTaskIdInWithDefinition(eq(traineeId), anyCollection()))
                                .thenReturn(List.of(taskProg(t1, def1, true), taskProg(t2, def1, true), taskProg(t3, def1, true)));
                TraineeRoadmapHierarchyResponse stepC = progressService.buildTraineeHierarchy(traineeId, roadmap);
                assertEquals(new BigDecimal("100.00"), stepC.getProgressSummary().getOverallProgressPercentage());
                assertEquals(12L, stepC.getActiveLevelId());
                assertEquals(23L, stepC.getActivePhaseId());
        }

        @Test
        @DisplayName("Empty Level is included in Roadmap denominator and locked in PROGRESSIVE mode when earlier Level is incomplete")
        void testEmptyLevelDenominatorAndLocking() {
                roadmap.setAccessMode(AccessMode.PROGRESSIVE);
                CheckDefinition def1 = buildCheckDef(1L, "Form");

                Level level1 = Level.builder().roadmap(roadmap).name("Level 1").weight(BigDecimal.valueOf(50.00))
                                .position(1).build();
                level1.setId(11L);
                Level emptyLevel2 = Level.builder().roadmap(roadmap).name("Empty Level 2").weight(BigDecimal.valueOf(50.00))
                                .position(2).build();
                emptyLevel2.setId(12L);

                Phase l1p1 = Phase.builder().level(level1).name("L1 P1").weight(BigDecimal.TEN).position(1).build();
                l1p1.setId(21L);
                Task t1 = Task.builder().phase(l1p1).name("T1").weight(BigDecimal.TEN).position(1).active(true).build();
                t1.setId(301L);
                l1p1.setTasks(new ArrayList<>(List.of(t1)));
                level1.setPhases(new ArrayList<>(List.of(l1p1)));
                emptyLevel2.setPhases(new ArrayList<>());

                when(levelRepository.findAllLevelsWithPhasesInRoadmap(1L)).thenReturn(List.of(level1, emptyLevel2));
                when(phaseRepository.findAllPhasesWithTasksInRoadmap(1L)).thenReturn(List.of(l1p1));
                when(checkAssignmentRepository.findByTaskIdInWithDefinition(anyCollection()))
                                .thenReturn(List.of(taskAssign(t1, def1)));

                // Level 1 incomplete (0%) -> emptyLevel2 is locked and counts in denominator (total weight = 100)
                when(traineeCheckProgressRepository.findByTraineeIdAndTaskIdInWithDefinition(eq(traineeId), anyCollection()))
                                .thenReturn(List.of());
                TraineeRoadmapHierarchyResponse incompleteResp = progressService.buildTraineeHierarchy(traineeId, roadmap);
                assertTrue(incompleteResp.getLevels().get(1).isLocked());
                assertEquals(new BigDecimal("100.00"), incompleteResp.getProgressSummary().getTotalCurriculumWeight());

                // Level 1 complete (100%) -> emptyLevel2 unlocks, overall = 50.00%
                when(traineeCheckProgressRepository.findByTraineeIdAndTaskIdInWithDefinition(eq(traineeId), anyCollection()))
                                .thenReturn(List.of(taskProg(t1, def1, true)));
                TraineeRoadmapHierarchyResponse completeResp = progressService.buildTraineeHierarchy(traineeId, roadmap);
                assertFalse(completeResp.getLevels().get(1).isLocked());
                assertEquals(new BigDecimal("50.00"), completeResp.getProgressSummary().getOverallProgressPercentage());
                assertNull(completeResp.getLevels().get(1).getPhases().isEmpty() ? null : "not-empty");
        }

        @Test
        @DisplayName("Should reject check toggle directly on a Container Task")
        void testToggleCheckOnContainerTaskRejected() {
                when(taskRepository.findById(10L)).thenReturn(Optional.of(containerTask));
                when(subtaskRepository.existsByTaskId(10L)).thenReturn(true);

                assertThrows(BusinessRuleException.class,
                                () -> progressService.toggleTaskCheckProgress(traineeId, 10L, 1L, true, false));
        }

        @Test
        @DisplayName("Should reject check toggle when CheckDefinition is not assigned to Task")
        void testToggleUnassignedCheckRejected() {
                Task leaf = Task.builder().phase(phase).name("Leaf").weight(BigDecimal.TEN).position(1).active(true)
                                .build();
                leaf.setId(55L);
                when(taskRepository.findById(55L)).thenReturn(Optional.of(leaf));
                when(subtaskRepository.existsByTaskId(55L)).thenReturn(false);
                when(checkAssignmentRepository.existsByTaskIdAndCheckDefinitionId(55L, 99L)).thenReturn(false);

                assertThrows(BusinessRuleException.class,
                                () -> progressService.toggleTaskCheckProgress(traineeId, 55L, 99L, true, false));
        }

        @Test
        @DisplayName("Should reject check toggle on locked Phase in PROGRESSIVE mode for non-admin")
        void testToggleCheckOnLockedPhaseRejectedForMember() {
                roadmap.setAccessMode(AccessMode.PROGRESSIVE);
                Phase phase2 = Phase.builder().level(level).name("Phase 2").weight(BigDecimal.TEN).position(2)
                                .build();
                phase2.setId(2L);
                Task lockedLeaf = Task.builder().phase(phase2).name("Locked Leaf").weight(BigDecimal.TEN).position(1)
                                .active(true).build();
                lockedLeaf.setId(77L);
                phase2.setTasks(new ArrayList<>(List.of(lockedLeaf)));
                level.setPhases(new ArrayList<>(List.of(phase, phase2)));

                when(taskRepository.findById(77L)).thenReturn(Optional.of(lockedLeaf));
                when(subtaskRepository.existsByTaskId(77L)).thenReturn(false);
                when(checkAssignmentRepository.existsByTaskIdAndCheckDefinitionId(77L, 1L)).thenReturn(true);
                when(levelRepository.findAllLevelsWithPhasesInRoadmap(1L)).thenReturn(List.of(level));
                when(phaseRepository.findAllPhasesWithTasksInRoadmap(1L)).thenReturn(List.of(phase, phase2));
                when(checkAssignmentRepository.findByTaskIdInWithDefinition(anyCollection())).thenReturn(List.of());
                when(checkAssignmentRepository.findBySubtaskIdInWithDefinition(anyCollection())).thenReturn(List.of());
                when(traineeCheckProgressRepository.findByTraineeIdAndTaskIdInWithDefinition(eq(traineeId),
                                anyCollection())).thenReturn(List.of());
                when(traineeCheckProgressRepository.findByTraineeIdAndSubtaskIdInWithDefinition(eq(traineeId),
                                anyCollection())).thenReturn(List.of());

                BusinessRuleException ex = assertThrows(BusinessRuleException.class,
                                () -> progressService.toggleTaskCheckProgress(traineeId, 77L, 1L, true, false));
                assertEquals("This phase is locked. Complete previous phases first.", ex.getMessage());
        }

        private CheckDefinition buildCheckDef(Long id, String name) {
                CheckDefinition def = CheckDefinition.builder().name(name).build();
                def.setId(id);
                return def;
        }

        private CheckAssignment subtaskAssign(Subtask subtask, CheckDefinition def) {
                return CheckAssignment.builder().subtask(subtask).checkDefinition(def).build();
        }

        private CheckAssignment taskAssign(Task task, CheckDefinition def) {
                return CheckAssignment.builder().task(task).checkDefinition(def).build();
        }

        private TraineeCheckProgress subtaskProg(Subtask subtask, CheckDefinition def, boolean completed) {
                return TraineeCheckProgress.builder().traineeId(traineeId).subtask(subtask).checkDefinition(def)
                                .completed(completed).build();
        }

        private TraineeCheckProgress taskProg(Task task, CheckDefinition def, boolean completed) {
                return TraineeCheckProgress.builder().traineeId(traineeId).task(task).checkDefinition(def)
                                .completed(completed).build();
        }
}
