package com.aikichun.domain.roadmap.service;

import com.aikichun.domain.check.entity.CheckAssignment;
import com.aikichun.domain.check.entity.CheckDefinition;
import com.aikichun.domain.check.repository.CheckAssignmentRepository;
import com.aikichun.domain.check.repository.CheckDefinitionRepository;
import com.aikichun.domain.progress.entity.TraineeCheckProgress;
import com.aikichun.domain.progress.repository.TraineeCheckProgressRepository;
import com.aikichun.domain.progress.repository.TraineeTaskProgressRepository;
import com.aikichun.domain.progress.service.TraineeProgressService;
import com.aikichun.domain.roadmap.dto.TraineeLevelResponse;
import com.aikichun.domain.roadmap.dto.TraineePhaseResponse;
import com.aikichun.domain.roadmap.dto.TraineeRoadmapHierarchyResponse;
import com.aikichun.domain.roadmap.dto.TraineeTaskResponse;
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
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TraineeRoadmapHierarchyServiceTest {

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
        @Mock
        private CheckAssignmentRepository checkAssignmentRepository;
        @Mock
        private CheckDefinitionRepository checkDefinitionRepository;
        @Mock
        private TraineeCheckProgressRepository traineeCheckProgressRepository;
        @Mock
        private TraineeTaskProgressRepository legacyProgressRepository;

        private TraineeProgressService traineeProgressService;
        private RoadmapService roadmapService;

        private final UUID traineeId = UUID.randomUUID();

        private Roadmap roadmap;
        private Level level1;
        private Phase phase1;
        private Phase phase2;
        private Task task1;
        private Task task2;
        private Subtask subtask1;
        private Subtask subtask2;
        private Subtask subtaskZeroCheck;

        @BeforeEach
        void setUp() {
                traineeProgressService = new TraineeProgressService(
                                legacyProgressRepository,
                                traineeCheckProgressRepository,
                                checkAssignmentRepository,
                                checkDefinitionRepository,
                                roadmapRepository,
                                levelRepository,
                                phaseRepository,
                                taskRepository,
                                subtaskRepository);
                roadmapService = new RoadmapService(
                                roadmapRepository,
                                levelRepository,
                                phaseRepository,
                                taskRepository,
                                checkAssignmentRepository,
                                traineeProgressService);

                roadmap = Roadmap.builder()
                                .name("Full Curriculum")
                                .description("Test Description")
                                .isActive(true)
                                .accessMode(AccessMode.OPEN)
                                .build();
                roadmap.setId(1L);

                level1 = Level.builder()
                                .roadmap(roadmap)
                                .name("Level 1 - Core")
                                .description("Core belt progression")
                                .weight(BigDecimal.valueOf(100.00))
                                .position(1)
                                .build();
                level1.setId(5L);

                phase1 = Phase.builder()
                                .level(level1)
                                .name("Phase 1 - Basics")
                                .description("Fundamentals of the system")
                                .weight(BigDecimal.valueOf(40.00))
                                .position(1)
                                .build();
                phase1.setId(10L);

                phase2 = Phase.builder()
                                .level(level1)
                                .name("Phase 2 - Advanced")
                                .description("Deep dive")
                                .weight(BigDecimal.valueOf(60.00))
                                .position(2)
                                .build();
                phase2.setId(20L);

                task1 = Task.builder()
                                .phase(phase1)
                                .name("Task 1.1")
                                .weight(BigDecimal.valueOf(25.00))
                                .position(1)
                                .active(true)
                                .build();
                task1.setId(100L);

                task2 = Task.builder()
                                .phase(phase1)
                                .name("Task 1.2 (Leaf Zero Check)")
                                .weight(BigDecimal.valueOf(75.00))
                                .position(2)
                                .active(true)
                                .build();
                task2.setId(101L);

                subtask1 = Subtask.builder().task(task1).code("S-1").title("Subtask 1")
                                .weight(BigDecimal.valueOf(40.00)).position(1).isMain(true).active(true).build();
                subtask1.setId(1001L);

                subtask2 = Subtask.builder().task(task1).code("S-2").title("Subtask 2")
                                .weight(BigDecimal.valueOf(60.00)).position(2).isMain(false).active(true).build();
                subtask2.setId(1002L);

                subtaskZeroCheck = Subtask.builder().task(task1).code("S-0").title("Subtask Zero Check")
                                .weight(BigDecimal.valueOf(50.00)).position(3).isMain(false).active(true).build();
                subtaskZeroCheck.setId(1003L);

                task1.setSubtasks(new ArrayList<>(List.of(subtask1, subtask2, subtaskZeroCheck)));
                task2.setSubtasks(new ArrayList<>());

                phase1.setTasks(new ArrayList<>(List.of(task1, task2)));
                phase2.setTasks(new ArrayList<>());

                level1.setPhases(new ArrayList<>(List.of(phase1, phase2)));
                roadmap.setLevels(new ArrayList<>(List.of(level1)));
        }

        @Test
        @DisplayName("Should preserve exact Level/Phase/Task/Subtask progress math (17.50% Phase 1, 7.00% Level 1), activeLevelId, and checks")
        void testGetTraineeRoadmapHierarchyComputations() {
                CheckDefinition def1 = CheckDefinition.builder().name("Knowledge").build();
                def1.setId(1L);
                CheckDefinition def2 = CheckDefinition.builder().name("Practice").build();
                def2.setId(2L);

                CheckAssignment a1 = CheckAssignment.builder().subtask(subtask1).checkDefinition(def1).build();
                CheckAssignment a2 = CheckAssignment.builder().subtask(subtask1).checkDefinition(def2).build();
                CheckAssignment a3 = CheckAssignment.builder().subtask(subtask2).checkDefinition(def1).build();
                CheckAssignment a4 = CheckAssignment.builder().subtask(subtask2).checkDefinition(def2).build();

                // Subtask 1: 2/2 (100%) -> 40 * 1.0 = 40; Subtask 2: 1/2 (50%) -> 60 * 0.5 = 30
                TraineeCheckProgress p1a = TraineeCheckProgress.builder().traineeId(traineeId).subtask(subtask1)
                                .checkDefinition(def1).completed(true).build();
                TraineeCheckProgress p1b = TraineeCheckProgress.builder().traineeId(traineeId).subtask(subtask1)
                                .checkDefinition(def2).completed(true).build();
                TraineeCheckProgress p2a = TraineeCheckProgress.builder().traineeId(traineeId).subtask(subtask2)
                                .checkDefinition(def1).completed(true).build();

                when(roadmapRepository.findFirstByIsActiveTrue()).thenReturn(Optional.of(roadmap));
                when(levelRepository.findAllLevelsWithPhasesInRoadmap(1L)).thenReturn(List.of(level1));
                when(phaseRepository.findAllPhasesWithTasksInRoadmap(1L)).thenReturn(List.of(phase1, phase2));
                when(checkAssignmentRepository.findBySubtaskIdInWithDefinition(anyCollection()))
                                .thenReturn(List.of(a1, a2, a3, a4));
                when(checkAssignmentRepository.findByTaskIdInWithDefinition(anyCollection())).thenReturn(List.of());
                when(traineeCheckProgressRepository.findByTraineeIdAndSubtaskIdInWithDefinition(eq(traineeId),
                                anyCollection()))
                                .thenReturn(List.of(p1a, p1b, p2a));
                when(traineeCheckProgressRepository.findByTraineeIdAndTaskIdInWithDefinition(eq(traineeId),
                                anyCollection()))
                                .thenReturn(List.of());

                TraineeRoadmapHierarchyResponse response = roadmapService.getTraineeRoadmapHierarchy(traineeId);

                assertNotNull(response);
                assertEquals(AccessMode.OPEN, response.getAccessMode());
                assertEquals(1, response.getLevels().size());
                assertEquals(5L, response.getActiveLevelId());
                assertEquals(10L, response.getActivePhaseId());

                TraineeLevelResponse lvl = response.getLevels().get(0);
                assertEquals("Level 1 - Core", lvl.getName());
                assertEquals(2, lvl.getPhasesCount());
                assertEquals(2, lvl.getTasksCount());
                assertFalse(lvl.isLocked());
                assertEquals(new BigDecimal("7.00"), lvl.getProgressPercentage());
                assertEquals(2, lvl.getPhases().size());

                TraineePhaseResponse ph1 = lvl.getPhases().get(0);
                assertEquals("Phase 1 - Basics", ph1.getName());
                assertEquals(5L, ph1.getLevelId());
                assertEquals(2, ph1.getTasksCount());
                assertFalse(ph1.isLocked());

                TraineeTaskResponse t1 = ph1.getTasks().get(0);
                TraineeTaskResponse t2 = ph1.getTasks().get(1);
                assertEquals(new BigDecimal("25.00"), t1.getPercentageOfPhase());
                assertEquals(new BigDecimal("75.00"), t2.getPercentageOfPhase());
                assertTrue(t1.isHasSubtasks());
                assertNull(t1.getProgress());
                assertFalse(t2.isHasSubtasks());
                assertNotNull(t2.getProgress());

                assertEquals(new BigDecimal("70.00"), t1.getProgressPercentage());
                assertEquals(new BigDecimal("0.00"), t2.getProgressPercentage());
                assertEquals(new BigDecimal("17.50"), ph1.getProgressPercentage());
                assertEquals(2, response.getProgressSummary().getTotalTasksCount());
                assertEquals(0, response.getProgressSummary().getCompletedTasksCount());
                assertEquals(1, response.getProgressSummary().getInProgressTasksCount());
                assertEquals(2, t1.getSubtasks().get(0).getChecks().size());
                assertEquals("Knowledge", t1.getSubtasks().get(0).getChecks().get(0).getName());
        }

        @Test
        @DisplayName("Should lock subsequent Phases and Levels when AccessMode is PROGRESSIVE")
        void testProgressiveAccessModeLocking() {
                roadmap.setAccessMode(AccessMode.PROGRESSIVE);

                Level level2 = Level.builder().roadmap(roadmap).name("Level 2").weight(BigDecimal.TEN).position(2).build();
                level2.setId(6L);
                Phase phase3 = Phase.builder().level(level2).name("Phase 3").weight(BigDecimal.TEN).position(1).build();
                phase3.setId(30L);
                phase3.setTasks(new ArrayList<>());
                level2.setPhases(new ArrayList<>(List.of(phase3)));

                when(roadmapRepository.findFirstByIsActiveTrue()).thenReturn(Optional.of(roadmap));
                when(levelRepository.findAllLevelsWithPhasesInRoadmap(1L)).thenReturn(List.of(level1, level2));
                when(phaseRepository.findAllPhasesWithTasksInRoadmap(1L)).thenReturn(List.of(phase1, phase2, phase3));
                when(checkAssignmentRepository.findBySubtaskIdInWithDefinition(anyCollection())).thenReturn(List.of());
                when(checkAssignmentRepository.findByTaskIdInWithDefinition(anyCollection())).thenReturn(List.of());
                when(traineeCheckProgressRepository.findByTraineeIdAndSubtaskIdInWithDefinition(eq(traineeId),
                                anyCollection())).thenReturn(List.of());
                when(traineeCheckProgressRepository.findByTraineeIdAndTaskIdInWithDefinition(eq(traineeId),
                                anyCollection())).thenReturn(List.of());

                TraineeRoadmapHierarchyResponse response = roadmapService.getTraineeRoadmapHierarchy(traineeId);

                assertEquals(AccessMode.PROGRESSIVE, response.getAccessMode());
                assertFalse(response.getLevels().get(0).isLocked());
                assertFalse(response.getLevels().get(0).getPhases().get(0).isLocked());
                assertTrue(response.getLevels().get(0).getPhases().get(1).isLocked());
                assertTrue(response.getLevels().get(1).isLocked());
                assertTrue(response.getLevels().get(1).getPhases().get(0).isLocked());
                assertEquals(5L, response.getActiveLevelId());
                assertEquals(10L, response.getActivePhaseId());
        }
}
