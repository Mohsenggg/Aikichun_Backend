package com.aikichun.domain.progress.dto;

import com.aikichun.domain.progress.engine.DynamicProgressEngine;
import com.aikichun.domain.progress.entity.TaskProgressStatus;
import com.aikichun.domain.progress.entity.TraineeTaskProgress;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Progress details for a check-owning item: either a Leaf Task (taskId != null, subtaskId == null)
 * or a Subtask (subtaskId != null, taskId = parent Task id).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TraineeItemProgressResponse {

    private Long id;
    private UUID traineeId;
    private Long taskId;
    private Long subtaskId;
    private Long phaseId;
    private String itemTitle;
    private boolean knowledge;
    private boolean practice;
    private boolean pressure;
    private boolean application;
    private BigDecimal progressPercentage;
    private TaskProgressStatus status;
    private int completedChecksCount;
    private int totalChecksCount;
    @Builder.Default
    private List<TraineeCheckProgressResponse> checks = new ArrayList<>();
    private Instant startedAt;
    private Instant completedAt;
    private Instant updatedAt;

    public static TraineeItemProgressResponse fromLegacyEntity(TraineeTaskProgress progress) {
        if (progress == null) return null;

        BigDecimal calculatedPercentage = DynamicProgressEngine.calculateTaskProgressPercentage(
                progress.isKnowledge(),
                progress.isPractice(),
                progress.isPressure(),
                progress.isApplication()
        );

        Long subtaskId = progress.getSubtask() != null ? progress.getSubtask().getId() : null;
        Long parentTaskId = progress.getTask() != null
                ? progress.getTask().getId()
                : (progress.getSubtask() != null && progress.getSubtask().getTask() != null
                        ? progress.getSubtask().getTask().getId()
                        : null);
        Long phaseId = progress.getTask() != null && progress.getTask().getPhase() != null
                ? progress.getTask().getPhase().getId()
                : (progress.getSubtask() != null
                        && progress.getSubtask().getTask() != null
                        && progress.getSubtask().getTask().getPhase() != null
                        ? progress.getSubtask().getTask().getPhase().getId()
                        : null);
        String title = progress.getSubtask() != null
                ? progress.getSubtask().getTitle()
                : (progress.getTask() != null ? progress.getTask().getName() : null);

        return TraineeItemProgressResponse.builder()
                .id(progress.getId())
                .traineeId(progress.getTraineeId())
                .taskId(parentTaskId)
                .subtaskId(subtaskId)
                .phaseId(phaseId)
                .itemTitle(title)
                .knowledge(progress.isKnowledge())
                .practice(progress.isPractice())
                .pressure(progress.isPressure())
                .application(progress.isApplication())
                .progressPercentage(calculatedPercentage)
                .status(progress.getStatus())
                .checks(new ArrayList<>())
                .startedAt(progress.getStartedAt())
                .completedAt(progress.getCompletedAt())
                .updatedAt(progress.getUpdatedAt())
                .build();
    }

    public static TraineeItemProgressResponse fromChecks(
            UUID traineeId,
            Long taskId,
            Long subtaskId,
            Long phaseId,
            String itemTitle,
            List<TraineeCheckProgressResponse> checks,
            Instant startedAt,
            Instant completedAt) {

        int total = checks != null ? checks.size() : 0;
        int completed = (int) (checks != null
                ? checks.stream().filter(TraineeCheckProgressResponse::isCompleted).count()
                : 0);

        BigDecimal percentage = DynamicProgressEngine.calculateTaskProgressPercentage(completed, total);
        TaskProgressStatus status = DynamicProgressEngine.deriveStatus(completed, total);

        return TraineeItemProgressResponse.builder()
                .id(null)
                .traineeId(traineeId)
                .taskId(taskId)
                .subtaskId(subtaskId)
                .phaseId(phaseId)
                .itemTitle(itemTitle)
                .completedChecksCount(completed)
                .totalChecksCount(total)
                .progressPercentage(percentage)
                .status(status)
                .checks(checks != null ? checks : new ArrayList<>())
                .startedAt(startedAt)
                .completedAt(completedAt)
                .updatedAt(null)
                .build();
    }

    public static TraineeItemProgressResponse defaultForItem(
            UUID traineeId,
            Long taskId,
            Long subtaskId,
            Long phaseId,
            String itemTitle) {
        return TraineeItemProgressResponse.builder()
                .id(null)
                .traineeId(traineeId)
                .taskId(taskId)
                .subtaskId(subtaskId)
                .phaseId(phaseId)
                .itemTitle(itemTitle)
                .completedChecksCount(0)
                .totalChecksCount(0)
                .progressPercentage(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP))
                .status(TaskProgressStatus.NOT_STARTED)
                .checks(new ArrayList<>())
                .build();
    }
}
