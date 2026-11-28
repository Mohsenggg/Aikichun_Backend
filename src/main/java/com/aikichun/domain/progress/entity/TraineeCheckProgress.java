package com.aikichun.domain.progress.entity;

import com.aikichun.common.entity.BaseEntity;
import com.aikichun.domain.check.entity.CheckDefinition;
import com.aikichun.domain.roadmap.entity.Subtask;
import com.aikichun.domain.roadmap.entity.Task;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * Tracks a trainee's completion of a CheckDefinition on either a Leaf Task
 * (task != null, subtask == null) or a Subtask (subtask != null, task == null).
 * XOR ownership and partial uniqueness are enforced at the PostgreSQL layer via V6.
 */
@Entity
@Table(
    name = "trainee_check_progress",
    indexes = {
        @Index(name = "idx_check_prog_trainee_id", columnList = "trainee_id"),
        @Index(name = "idx_check_prog_task_id", columnList = "task_id"),
        @Index(name = "idx_check_prog_subtask_id", columnList = "subtask_id"),
        @Index(name = "idx_check_prog_check_id", columnList = "check_definition_id")
    }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TraineeCheckProgress extends BaseEntity {

    @Column(name = "trainee_id", nullable = false)
    private UUID traineeId;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "task_id", nullable = true)
    private Task task;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "subtask_id", nullable = true)
    private Subtask subtask;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "check_definition_id", nullable = false)
    private CheckDefinition checkDefinition;

    @Column(name = "completed", nullable = false)
    @Builder.Default
    private boolean completed = false;

    @Column(name = "completed_at")
    private Instant completedAt;
}
