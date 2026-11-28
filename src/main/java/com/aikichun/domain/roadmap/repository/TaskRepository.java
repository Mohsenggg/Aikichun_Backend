package com.aikichun.domain.roadmap.repository;

import com.aikichun.domain.roadmap.entity.Task;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface TaskRepository extends JpaRepository<Task, Long> {

    List<Task> findByPhaseIdOrderByPositionAsc(Long phaseId);

    Optional<Task> findByIdAndPhaseId(Long id, Long phaseId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM Task t WHERE t.id = :id")
    Optional<Task> findByIdForUpdate(@Param("id") Long id);

    @Query("SELECT COALESCE(MAX(t.position), 0) FROM Task t WHERE t.phase.id = :phaseId")
    int findMaxPositionByPhaseId(@Param("phaseId") Long phaseId);

    @Query("SELECT t.id FROM Task t WHERE t.phase.id = :phaseId")
    List<Long> findAllIdsByPhaseId(@Param("phaseId") Long phaseId);

    @Query("SELECT t.id FROM Task t WHERE t.phase.level.id = :levelId")
    List<Long> findAllIdsByLevelId(@Param("levelId") Long levelId);

    @Query("SELECT COUNT(t) > 0 FROM Task t " +
           "WHERE t.phase.level.roadmap.id = :roadmapId " +
           "AND LOWER(t.code) = LOWER(:code) " +
           "AND (:excludeTaskId IS NULL OR t.id != :excludeTaskId)")
    boolean existsByRoadmapIdAndCodeIgnoreCase(@Param("roadmapId") Long roadmapId,
                                               @Param("code") String code,
                                               @Param("excludeTaskId") Long excludeTaskId);

    /**
     * Third query of the three-query JOIN FETCH pattern (avoids MultipleBagFetchException).
     * Never filter s.active in WHERE here, as doing so turns LEFT JOIN into INNER JOIN and drops Leaf Tasks.
     */
    @Query("SELECT DISTINCT t FROM Task t " +
           "JOIN FETCH t.phase p " +
           "JOIN FETCH p.level l " +
           "LEFT JOIN FETCH t.subtasks s " +
           "WHERE l.roadmap.id = :roadmapId")
    List<Task> findAllTasksWithSubtasksInRoadmap(@Param("roadmapId") Long roadmapId);

    @Query("SELECT DISTINCT t FROM Task t " +
           "JOIN FETCH t.phase p " +
           "LEFT JOIN FETCH t.subtasks s " +
           "WHERE p.level.id = :levelId")
    List<Task> findAllTasksWithSubtasksInLevel(@Param("levelId") Long levelId);
}
