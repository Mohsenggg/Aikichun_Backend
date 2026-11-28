package com.aikichun.domain.roadmap.repository;

import com.aikichun.domain.roadmap.entity.Subtask;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface SubtaskRepository extends JpaRepository<Subtask, Long> {

    List<Subtask> findByTaskIdOrderByPositionAsc(Long taskId);

    Optional<Subtask> findByIdAndTaskId(Long id, Long taskId);

    boolean existsByTaskId(Long taskId);

    long countByTaskId(Long taskId);

    @Query("SELECT COALESCE(MAX(s.position), 0) FROM Subtask s WHERE s.task.id = :taskId")
    int findMaxPositionByTaskId(@Param("taskId") Long taskId);

    @Query("SELECT s.id FROM Subtask s WHERE s.task.id = :taskId")
    List<Long> findAllIdsByTaskId(@Param("taskId") Long taskId);

    @Query("SELECT s.id FROM Subtask s WHERE s.task.phase.id = :phaseId")
    List<Long> findAllIdsByPhaseId(@Param("phaseId") Long phaseId);

    @Query("SELECT s.id FROM Subtask s WHERE s.task.phase.level.id = :levelId")
    List<Long> findAllIdsByLevelId(@Param("levelId") Long levelId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE Subtask s SET s.isMain = false WHERE s.task.id = :taskId")
    void resetMainSubtaskInTask(@Param("taskId") Long taskId);
}
