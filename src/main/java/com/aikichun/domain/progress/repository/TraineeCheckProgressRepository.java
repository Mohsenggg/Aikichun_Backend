package com.aikichun.domain.progress.repository;

import com.aikichun.domain.progress.entity.TraineeCheckProgress;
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
public interface TraineeCheckProgressRepository extends JpaRepository<TraineeCheckProgress, Long> {

    Optional<TraineeCheckProgress> findByTraineeIdAndTaskIdAndCheckDefinitionId(
            UUID traineeId, Long taskId, Long checkDefinitionId);

    Optional<TraineeCheckProgress> findByTraineeIdAndSubtaskIdAndCheckDefinitionId(
            UUID traineeId, Long subtaskId, Long checkDefinitionId);

    List<TraineeCheckProgress> findByTraineeIdAndTaskId(UUID traineeId, Long taskId);

    List<TraineeCheckProgress> findByTraineeIdAndSubtaskId(UUID traineeId, Long subtaskId);

    @Query("SELECT cp FROM TraineeCheckProgress cp " +
           "JOIN FETCH cp.checkDefinition cd " +
           "WHERE cp.traineeId = :traineeId AND cp.task.id IN :taskIds")
    List<TraineeCheckProgress> findByTraineeIdAndTaskIdInWithDefinition(
            @Param("traineeId") UUID traineeId,
            @Param("taskIds") Collection<Long> taskIds);

    @Query("SELECT cp FROM TraineeCheckProgress cp " +
           "JOIN FETCH cp.checkDefinition cd " +
           "WHERE cp.traineeId = :traineeId AND cp.subtask.id IN :subtaskIds")
    List<TraineeCheckProgress> findByTraineeIdAndSubtaskIdInWithDefinition(
            @Param("traineeId") UUID traineeId,
            @Param("subtaskIds") Collection<Long> subtaskIds);

    boolean existsByTaskId(Long taskId);

    boolean existsByTaskIdAndCompletedTrue(Long taskId);

    boolean existsByTaskIdIn(Collection<Long> taskIds);

    boolean existsBySubtaskId(Long subtaskId);

    boolean existsBySubtaskIdIn(Collection<Long> subtaskIds);

    boolean existsByCheckDefinitionId(Long checkDefinitionId);

    @Modifying(flushAutomatically = true)
    @Query("UPDATE TraineeCheckProgress cp SET cp.task = null, cp.subtask = :subtask WHERE cp.task.id = :taskId")
    int migrateTaskProgressToSubtask(@Param("taskId") Long taskId, @Param("subtask") Subtask subtask);

    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM TraineeCheckProgress cp WHERE cp.task.id = :taskId AND cp.completed = false")
    void deleteByTaskIdAndCompletedFalse(@Param("taskId") Long taskId);
}
