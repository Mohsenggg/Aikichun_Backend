package com.aikichun.domain.progress.engine;

import com.aikichun.domain.check.dto.CheckDefinitionResponse;
import com.aikichun.domain.check.entity.CheckAssignment;
import com.aikichun.domain.check.entity.CheckDefinition;
import com.aikichun.domain.progress.dto.TraineeCheckProgressResponse;
import com.aikichun.domain.progress.dto.TraineeItemProgressResponse;
import com.aikichun.domain.progress.dto.TraineeRoadmapProgressResponse;
import com.aikichun.domain.progress.entity.TraineeCheckProgress;
import com.aikichun.domain.roadmap.dto.PriorityTaskResponse;
import com.aikichun.domain.roadmap.dto.TraineeLevelResponse;
import com.aikichun.domain.roadmap.dto.TraineePhaseResponse;
import com.aikichun.domain.roadmap.dto.TraineeRoadmapHierarchyResponse;
import com.aikichun.domain.roadmap.dto.TraineeSubtaskResponse;
import com.aikichun.domain.roadmap.dto.TraineeTaskResponse;
import com.aikichun.domain.roadmap.entity.AccessMode;
import com.aikichun.domain.roadmap.entity.Level;
import com.aikichun.domain.roadmap.entity.Phase;
import com.aikichun.domain.roadmap.entity.Roadmap;
import com.aikichun.domain.roadmap.entity.Subtask;
import com.aikichun.domain.roadmap.entity.Task;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Single source of truth for Step 2 4-layer weighted progress calculation across
 * Roadmap -> Level -> Phase -> Task (Leaf or Container) -> Subtask.
 *
 * All intermediate fractions use BigDecimal scale 6 (HALF_UP) and round to
 * scale 2 only for final output fields, ensuring zero rounding drift between
 * TraineeRoadmapHierarchyResponse and TraineeRoadmapProgressResponse.
 */
public final class RoadmapProgressCalculator {

    private static final BigDecimal DEFAULT_WEIGHT = BigDecimal.valueOf(10.00);
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100.00);

    private RoadmapProgressCalculator() {
    }

    public static TraineeRoadmapHierarchyResponse computeHierarchy(
            UUID traineeId,
            Roadmap roadmap,
            List<Level> levels,
            Map<Long, List<CheckAssignment>> taskAssignmentsByTaskId,
            Map<Long, List<CheckAssignment>> subtaskAssignmentsBySubtaskId,
            Map<String, TraineeCheckProgress> taskCheckProgressMap,
            Map<String, TraineeCheckProgress> subtaskCheckProgressMap) {

        AccessMode accessMode = roadmap.getAccessMode() != null ? roadmap.getAccessMode() : AccessMode.OPEN;

        List<Level> orderedLevels = levels == null ? Collections.emptyList()
                : levels.stream()
                        .filter(Objects::nonNull)
                        .sorted(Comparator.comparingInt(Level::getPosition))
                        .toList();

        BigDecimal totalRoadmapWeight = BigDecimal.ZERO;
        for (Level level : orderedLevels) {
            totalRoadmapWeight = totalRoadmapWeight.add(positiveWeightOrDefault(level.getWeight()));
        }

        BigDecimal earnedRoadmapPoints = BigDecimal.ZERO;
        int totalTasksCount = 0;
        int completedTasksCount = 0;
        int inProgressTasksCount = 0;

        List<TraineeLevelResponse> levelResponses = new ArrayList<>();

        for (Level level : orderedLevels) {
            BigDecimal levelWeight = positiveWeightOrDefault(level.getWeight());
            BigDecimal percentageOfRoadmap = DynamicProgressEngine.calculatePercentage(levelWeight, totalRoadmapWeight);

            List<Phase> orderedPhases = level.getPhases() == null ? Collections.emptyList()
                    : level.getPhases().stream()
                            .filter(Objects::nonNull)
                            .sorted(Comparator.comparingInt(Phase::getPosition))
                            .toList();

            BigDecimal totalPhaseWeightInLevel = BigDecimal.ZERO;
            BigDecimal earnedPhasePointsInLevel = BigDecimal.ZERO;
            List<TraineePhaseResponse> phaseResponses = new ArrayList<>();
            int levelTasksCount = 0;

            for (Phase phase : orderedPhases) {
                BigDecimal phaseWeight = positiveWeightOrDefault(phase.getWeight());
                totalPhaseWeightInLevel = totalPhaseWeightInLevel.add(phaseWeight);

                List<Task> activeTasks = phase.getTasks() == null ? Collections.emptyList()
                        : phase.getTasks().stream()
                                .filter(Objects::nonNull)
                                .filter(Task::isActive)
                                .sorted(Comparator.comparingInt(Task::getPosition))
                                .toList();

                // All active Tasks in Phase contribute to Phase denominator
                BigDecimal totalTaskWeightInPhase = BigDecimal.ZERO;
                for (Task task : activeTasks) {
                    totalTaskWeightInPhase = totalTaskWeightInPhase.add(positiveWeightOrDefault(task.getWeight()));
                }

                BigDecimal earnedTaskPointsInPhase = BigDecimal.ZERO;
                List<TraineeTaskResponse> taskResponses = new ArrayList<>();

                for (Task task : activeTasks) {
                    totalTasksCount++;
                    BigDecimal taskWeight = positiveWeightOrDefault(task.getWeight());
                    BigDecimal percentageOfPhase = DynamicProgressEngine.calculatePercentage(taskWeight, totalTaskWeightInPhase);

                    List<Subtask> allSubtasks = task.getSubtasks() == null ? Collections.emptyList() : task.getSubtasks();
                    // Check-ownership delegation: true iff Task owns >= 1 Subtask (active or inactive)
                    boolean hasSubtasks = !allSubtasks.isEmpty();

                    BigDecimal taskFraction;
                    BigDecimal taskProgressPercentage;
                    List<CheckDefinitionResponse> directTaskChecks = Collections.emptyList();
                    TraineeItemProgressResponse directTaskProgress = null;
                    List<TraineeSubtaskResponse> subtaskResponses = new ArrayList<>();

                    if (!hasSubtasks) {
                        // Direct checks on Task (0 subtasks)
                        List<CheckAssignment> assignments = taskAssignmentsByTaskId.getOrDefault(task.getId(), Collections.emptyList());
                        directTaskChecks = assignments.stream()
                                .map(a -> CheckDefinitionResponse.fromEntity(a.getCheckDefinition()))
                                .toList();

                        directTaskProgress = buildItemProgress(
                                traineeId,
                                task.getId(),
                                null,
                                phase.getId(),
                                task.getName(),
                                assignments,
                                taskCheckProgressMap,
                                task.getId()
                        );

                        int totalChecks = directTaskProgress.getTotalChecksCount();
                        int completedChecks = directTaskProgress.getCompletedChecksCount();

                        taskFraction = DynamicProgressEngine.calculateChecksFraction(completedChecks, totalChecks);
                        taskProgressPercentage = directTaskProgress.getProgressPercentage();

                        if (totalChecks > 0) {
                            if (completedChecks == totalChecks) {
                                completedTasksCount++;
                            } else if (completedChecks > 0) {
                                inProgressTasksCount++;
                            }
                        }
                    } else {
                        // Delegated checks on Subtasks (1..N subtasks; zero-check subtasks excluded from Task denominator)
                        List<Subtask> activeSubtasks = allSubtasks.stream()
                                .filter(Objects::nonNull)
                                .filter(Subtask::isActive)
                                .sorted(Comparator.comparingInt(Subtask::getPosition))
                                .toList();

                        BigDecimal totalSubtaskWeightWithChecks = BigDecimal.ZERO;
                        BigDecimal earnedSubtaskPoints = BigDecimal.ZERO;
                        boolean allCheckableSubtasksCompleted = true;
                        boolean anySubtaskCheckCompleted = false;

                        for (Subtask subtask : activeSubtasks) {
                            List<CheckAssignment> assignments = subtaskAssignmentsBySubtaskId
                                    .getOrDefault(subtask.getId(), Collections.emptyList());
                            List<CheckDefinitionResponse> subtaskChecks = assignments.stream()
                                    .map(a -> CheckDefinitionResponse.fromEntity(a.getCheckDefinition()))
                                    .toList();

                            TraineeItemProgressResponse subtaskProgress = buildItemProgress(
                                    traineeId,
                                    task.getId(),
                                    subtask.getId(),
                                    phase.getId(),
                                    subtask.getTitle(),
                                    assignments,
                                    subtaskCheckProgressMap,
                                    subtask.getId()
                            );

                            int totalChecks = subtaskProgress.getTotalChecksCount();
                            int completedChecks = subtaskProgress.getCompletedChecksCount();
                            BigDecimal subtaskWeight = positiveWeightOrDefault(subtask.getWeight());

                            if (totalChecks > 0) {
                                totalSubtaskWeightWithChecks = totalSubtaskWeightWithChecks.add(subtaskWeight);
                                BigDecimal subtaskFraction = DynamicProgressEngine.calculateChecksFraction(completedChecks, totalChecks);
                                earnedSubtaskPoints = earnedSubtaskPoints.add(subtaskWeight.multiply(subtaskFraction));

                                if (completedChecks > 0) {
                                    anySubtaskCheckCompleted = true;
                                }
                                if (completedChecks < totalChecks) {
                                    allCheckableSubtasksCompleted = false;
                                }
                            }

                            subtaskResponses.add(TraineeSubtaskResponse.builder()
                                    .id(subtask.getId())
                                    .taskId(task.getId())
                                    .code(subtask.getCode())
                                    .title(subtask.getTitle())
                                    .description(subtask.getDescription())
                                    .link(subtask.getLink())
                                    .weight(subtask.getWeight())
                                    .position(subtask.getPosition())
                                    .isMain(subtask.isMain())
                                    .active(subtask.isActive())
                                    .checks(subtaskChecks)
                                    .progress(subtaskProgress)
                                    .build());
                        }

                        taskFraction = DynamicProgressEngine.calculateFraction(earnedSubtaskPoints, totalSubtaskWeightWithChecks);
                        taskProgressPercentage = DynamicProgressEngine.fractionToPercentage(taskFraction);

                        if (totalSubtaskWeightWithChecks.compareTo(BigDecimal.ZERO) > 0) {
                            if (allCheckableSubtasksCompleted) {
                                completedTasksCount++;
                            } else if (anySubtaskCheckCompleted) {
                                inProgressTasksCount++;
                            }
                        }
                    }

                    earnedTaskPointsInPhase = earnedTaskPointsInPhase.add(taskWeight.multiply(taskFraction));

                    taskResponses.add(TraineeTaskResponse.builder()
                            .id(task.getId())
                            .phaseId(phase.getId())
                            .priorityTask(PriorityTaskResponse.fromEntity(task.getPriority()))
                            .code(task.getCode())
                            .name(task.getName())
                            .description(task.getDescription())
                            .link(task.getLink())
                            .weight(task.getWeight())
                            .position(task.getPosition())
                            .progressPercentage(taskProgressPercentage)
                            .percentageOfPhase(percentageOfPhase)
                            .hasSubtasks(hasSubtasks)
                            .checks(directTaskChecks)
                            .progress(directTaskProgress)
                            .subtasks(subtaskResponses)
                            .build());
                }

                BigDecimal phaseFraction = DynamicProgressEngine.calculateFraction(earnedTaskPointsInPhase, totalTaskWeightInPhase);
                BigDecimal phaseProgressPercentage = DynamicProgressEngine.fractionToPercentage(phaseFraction);

                earnedPhasePointsInLevel = earnedPhasePointsInLevel.add(phaseWeight.multiply(phaseFraction));
                levelTasksCount += taskResponses.size();

                phaseResponses.add(TraineePhaseResponse.builder()
                        .id(phase.getId())
                        .levelId(level.getId())
                        .name(phase.getName())
                        .description(phase.getDescription())
                        .link(phase.getLink())
                        .weight(phase.getWeight())
                        .position(phase.getPosition())
                        .progressPercentage(phaseProgressPercentage)
                        .tasksCount(taskResponses.size())
                        .tasks(taskResponses)
                        .build());
            }

            BigDecimal levelFraction = DynamicProgressEngine.calculateFraction(earnedPhasePointsInLevel, totalPhaseWeightInLevel);
            BigDecimal levelProgressPercentage = DynamicProgressEngine.fractionToPercentage(levelFraction);

            earnedRoadmapPoints = earnedRoadmapPoints.add(levelWeight.multiply(levelFraction));

            levelResponses.add(TraineeLevelResponse.builder()
                    .id(level.getId())
                    .roadmapId(roadmap.getId())
                    .name(level.getName())
                    .description(level.getDescription())
                    .link(level.getLink())
                    .weight(level.getWeight())
                    .position(level.getPosition())
                    .progressPercentage(levelProgressPercentage)
                    .percentageOfRoadmap(percentageOfRoadmap)
                    .phasesCount(phaseResponses.size())
                    .tasksCount(levelTasksCount)
                    .phases(phaseResponses)
                    .build());
        }

        applyCrossLevelPhaseLocking(levelResponses, accessMode);
        ActiveHint activeHint = resolveActiveHint(levelResponses);

        BigDecimal overallPercentage = DynamicProgressEngine.calculatePercentage(earnedRoadmapPoints, totalRoadmapWeight);

        TraineeRoadmapProgressResponse progressSummary = TraineeRoadmapProgressResponse.builder()
                .traineeId(traineeId)
                .roadmapId(roadmap.getId())
                .overallProgressPercentage(overallPercentage)
                .totalCurriculumWeight(totalRoadmapWeight.setScale(DynamicProgressEngine.DISPLAY_SCALE, RoundingMode.HALF_UP))
                .earnedWeightedPoints(earnedRoadmapPoints.setScale(DynamicProgressEngine.DISPLAY_SCALE, RoundingMode.HALF_UP))
                .totalTasksCount(totalTasksCount)
                .completedTasksCount(completedTasksCount)
                .inProgressTasksCount(inProgressTasksCount)
                .build();

        return TraineeRoadmapHierarchyResponse.builder()
                .id(roadmap.getId())
                .name(roadmap.getName())
                .description(roadmap.getDescription())
                .isActive(roadmap.isActive())
                .accessMode(accessMode)
                .levels(levelResponses)
                .activeLevelId(activeHint.activeLevelId())
                .activePhaseId(activeHint.activePhaseId())
                .progressSummary(progressSummary)
                .build();
    }

    public static void applyCrossLevelPhaseLocking(List<TraineeLevelResponse> levels, AccessMode accessMode) {
        if (levels == null || levels.isEmpty()) {
            return;
        }
        if (accessMode != AccessMode.PROGRESSIVE) {
            for (TraineeLevelResponse level : levels) {
                level.setLocked(false);
                if (level.getPhases() != null) {
                    level.getPhases().forEach(p -> p.setLocked(false));
                }
            }
            return;
        }

        List<TraineePhaseResponse> flatPhases = new ArrayList<>();
        for (TraineeLevelResponse level : levels) {
            if (level.getPhases() != null) {
                flatPhases.addAll(level.getPhases());
            }
        }

        int firstIncompleteIndex = flatPhases.size();
        for (int i = 0; i < flatPhases.size(); i++) {
            BigDecimal pct = flatPhases.get(i).getProgressPercentage();
            if (pct == null || pct.compareTo(HUNDRED) < 0) {
                firstIncompleteIndex = i;
                break;
            }
        }
        for (int i = 0; i < flatPhases.size(); i++) {
            flatPhases.get(i).setLocked(i > firstIncompleteIndex);
        }

        boolean hasIncompleteEarlierPhase = false;
        for (TraineeLevelResponse level : levels) {
            List<TraineePhaseResponse> phases = level.getPhases();
            if (phases == null || phases.isEmpty()) {
                level.setLocked(hasIncompleteEarlierPhase);
            } else {
                level.setLocked(phases.stream().allMatch(TraineePhaseResponse::isLocked));
                boolean levelHasIncompletePhase = phases.stream()
                        .anyMatch(p -> p.getProgressPercentage() == null || p.getProgressPercentage().compareTo(HUNDRED) < 0);
                if (levelHasIncompletePhase) {
                    hasIncompleteEarlierPhase = true;
                }
            }
        }
    }

    private static ActiveHint resolveActiveHint(List<TraineeLevelResponse> levels) {
        if (levels == null || levels.isEmpty()) {
            return new ActiveHint(null, null);
        }

        List<TraineePhaseResponse> flatPhases = new ArrayList<>();
        for (TraineeLevelResponse level : levels) {
            if (level.getPhases() != null) {
                flatPhases.addAll(level.getPhases());
            }
        }

        if (flatPhases.isEmpty()) {
            return new ActiveHint(levels.get(0).getId(), null);
        }

        for (TraineePhaseResponse phase : flatPhases) {
            if (!phase.isLocked() && (phase.getProgressPercentage() == null || phase.getProgressPercentage().compareTo(HUNDRED) < 0)) {
                return new ActiveHint(phase.getLevelId(), phase.getId());
            }
        }

        TraineePhaseResponse lastPhase = flatPhases.get(flatPhases.size() - 1);
        return new ActiveHint(lastPhase.getLevelId(), lastPhase.getId());
    }

    private record ActiveHint(Long activeLevelId, Long activePhaseId) {
    }

    public static TraineeItemProgressResponse buildItemProgress(
            UUID traineeId,
            Long taskId,
            Long subtaskId,
            Long phaseId,
            String itemTitle,
            List<CheckAssignment> assignments,
            Map<String, TraineeCheckProgress> progressMap,
            Long ownerKeyId) {

        List<TraineeCheckProgressResponse> checkResponses = new ArrayList<>();
        List<Instant> assignedCompletedAts = new ArrayList<>();

        for (CheckAssignment assignment : assignments) {
            CheckDefinition def = assignment.getCheckDefinition();
            TraineeCheckProgress p = progressMap.get(ownerKeyId + "_" + def.getId());
            boolean completed = p != null && p.isCompleted();
            Instant completedAt = (completed && p.getCompletedAt() != null) ? p.getCompletedAt() : null;
            if (completedAt != null) {
                assignedCompletedAts.add(completedAt);
            }
            checkResponses.add(TraineeCheckProgressResponse.builder()
                    .checkDefinitionId(def.getId())
                    .name(def.getName())
                    .description(def.getDescription())
                    .completed(completed)
                    .completedAt(completedAt)
                    .build());
        }

        Instant startedAt = assignedCompletedAts.stream().min(Instant::compareTo).orElse(null);
        boolean allDone = !checkResponses.isEmpty()
                && checkResponses.stream().allMatch(TraineeCheckProgressResponse::isCompleted);
        Instant completedAt = allDone
                ? assignedCompletedAts.stream().max(Instant::compareTo).orElse(null)
                : null;

        return TraineeItemProgressResponse.fromChecks(
                traineeId,
                taskId,
                subtaskId,
                phaseId,
                itemTitle,
                checkResponses,
                startedAt,
                completedAt
        );
    }

    private static BigDecimal positiveWeightOrDefault(BigDecimal weight) {
        return (weight != null && weight.compareTo(BigDecimal.ZERO) > 0) ? weight : DEFAULT_WEIGHT;
    }
}
