package com.aikichun.domain.progress.repository;

import com.aikichun.domain.progress.entity.TraineeTaskProgress;
import com.aikichun.domain.roadmap.entity.Subtask;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface TraineeTaskProgressRepository extends JpaRepository<TraineeTaskProgress, Long> {

    Optional<TraineeTaskProgress> findByTraineeIdAndSubtaskId(UUID traineeId, Long subtaskId);

    List<TraineeTaskProgress> findByTraineeIdAndSubtaskIdIn(UUID traineeId, Collection<Long> subtaskIds);

    List<TraineeTaskProgress> findByTraineeId(UUID traineeId);

    boolean existsByTaskId(Long taskId);

    boolean existsByTaskIdIn(Collection<Long> taskIds);

    boolean existsBySubtaskId(Long subtaskId);

    boolean existsBySubtaskIdIn(Collection<Long> subtaskIds);

    @Modifying(flushAutomatically = true)
    @Query("UPDATE TraineeTaskProgress tp SET tp.task = null, tp.subtask = :subtask WHERE tp.task.id = :taskId")
    int migrateTaskProgressToSubtask(@Param("taskId") Long taskId, @Param("subtask") Subtask subtask);
}
