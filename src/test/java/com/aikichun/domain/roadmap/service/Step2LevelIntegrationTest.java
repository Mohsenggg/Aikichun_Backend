package com.aikichun.domain.roadmap.service;

import com.aikichun.common.exception.BusinessRuleException;
import com.aikichun.domain.check.dto.CheckDefinitionRequest;
import com.aikichun.domain.check.dto.CheckDefinitionResponse;
import com.aikichun.domain.check.service.CheckDefinitionService;
import com.aikichun.domain.progress.service.TraineeProgressService;
import com.aikichun.domain.roadmap.dto.LevelRequest;
import com.aikichun.domain.roadmap.dto.LevelResponse;
import com.aikichun.domain.roadmap.dto.PhaseRequest;
import com.aikichun.domain.roadmap.dto.PhaseResponse;
import com.aikichun.domain.roadmap.dto.RoadmapHierarchyResponse;
import com.aikichun.domain.roadmap.dto.RoadmapRequest;
import com.aikichun.domain.roadmap.dto.TaskRequest;
import com.aikichun.domain.roadmap.dto.TaskResponse;
import com.aikichun.domain.roadmap.dto.TraineeLevelResponse;
import com.aikichun.domain.roadmap.dto.TraineeRoadmapHierarchyResponse;
import com.aikichun.domain.roadmap.entity.AccessMode;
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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@Transactional
class Step2LevelIntegrationTest {

    @Autowired private RoadmapService roadmapService;
    @Autowired private LevelService levelService;
    @Autowired private PhaseService phaseService;
    @Autowired private TaskService taskService;
    @Autowired private CheckDefinitionService checkDefinitionService;
    @Autowired private TraineeProgressService traineeProgressService;
    @Autowired private UserRepository userRepository;
    @PersistenceContext private EntityManager entityManager;

    @Test
    @DisplayName("Coach Level Builder endpoint query, Phase move between Levels, and cross-Level PROGRESSIVE unlock on PostgreSQL")
    void testLevelBuilderPhaseMoveAndCrossLevelProgressiveUnlock() {
        User trainee = userRepository.findAll().stream().findFirst().orElseThrow();
        UUID traineeId = trainee.getId();

        RoadmapHierarchyResponse initialRoadmap = roadmapService.getCoachRoadmapHierarchy(true);

        // Switch roadmap to PROGRESSIVE for this test transaction
        roadmapService.updateRoadmap(initialRoadmap.getId(), RoadmapRequest.builder()
                .name(initialRoadmap.getName())
                .description(initialRoadmap.getDescription())
                .isActive(true)
                .accessMode(AccessMode.PROGRESSIVE)
                .build());

        CheckDefinitionResponse check = checkDefinitionService.createCheckDefinition(
                CheckDefinitionRequest.builder().name("S2-Check-" + UUID.randomUUID()).build());

        LevelResponse levelA = levelService.createLevel(LevelRequest.builder()
                .name("IT Level A")
                .weight(BigDecimal.valueOf(50.00))
                .build());
        LevelResponse levelB = levelService.createLevel(LevelRequest.builder()
                .name("IT Level B")
                .weight(BigDecimal.valueOf(50.00))
                .build());

        PhaseResponse phaseInA = phaseService.createPhase(PhaseRequest.builder()
                .levelId(levelA.getId())
                .name("Phase A1")
                .weight(BigDecimal.TEN)
                .build());
        PhaseResponse phaseToMove = phaseService.createPhase(PhaseRequest.builder()
                .levelId(levelA.getId())
                .name("Phase Movable")
                .weight(BigDecimal.TEN)
                .build());

        // Move phaseToMove from levelA -> levelB
        PhaseResponse movedPhase = phaseService.updatePhase(phaseToMove.getId(), PhaseRequest.builder()
                .levelId(levelB.getId())
                .name("Phase Movable")
                .weight(BigDecimal.TEN)
                .build());
        assertEquals(levelB.getId(), movedPhase.getLevelId());

        TaskResponse taskInA = taskService.createTask(TaskRequest.builder()
                .phaseId(phaseInA.getId())
                .name("Task A1")
                .weight(BigDecimal.TEN)
                .checkDefinitionIds(List.of(check.getId()))
                .build());
        TaskResponse taskInB = taskService.createTask(TaskRequest.builder()
                .phaseId(movedPhase.getId())
                .name("Task B1")
                .weight(BigDecimal.TEN)
                .checkDefinitionIds(List.of(check.getId()))
                .build());

        entityManager.flush();
        entityManager.clear();

        // Coach Level Builder single-level query returns scoped Phases & Tasks
        LevelResponse builderA = roadmapService.getCoachLevelHierarchy(levelA.getId(), true);
        assertEquals(1, builderA.getPhasesCount());
        assertEquals(1, builderA.getTasksCount());
        assertEquals(phaseInA.getId(), builderA.getPhases().get(0).getId());
        assertEquals(taskInA.getId(), builderA.getPhases().get(0).getTasks().get(0).getId());

        // In PROGRESSIVE mode, if earlier default Level 1 phases are < 100%, both levelA and levelB are locked for MEMBER
        TraineeRoadmapHierarchyResponse hierarchy = roadmapService.getTraineeRoadmapHierarchy(traineeId);
        TraineeLevelResponse respB = hierarchy.getLevels().stream()
                .filter(l -> l.getId().equals(levelB.getId()))
                .findFirst()
                .orElseThrow();
        assertTrue(respB.isLocked());
        assertTrue(respB.getPhases().get(0).isLocked());

        // MEMBER cannot toggle check in locked phaseB
        assertThrows(BusinessRuleException.class, () -> traineeProgressService.toggleTaskCheckProgress(
                traineeId, taskInB.getId(), check.getId(), true, false));
    }
}
