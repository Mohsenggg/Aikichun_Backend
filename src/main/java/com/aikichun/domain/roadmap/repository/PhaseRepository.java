package com.aikichun.domain.roadmap.repository;

import com.aikichun.domain.roadmap.entity.Phase;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PhaseRepository extends JpaRepository<Phase, Long> {

    List<Phase> findByLevelIdOrderByPositionAsc(Long levelId);

    Optional<Phase> findByIdAndLevelId(Long id, Long levelId);

    @Query("SELECT COALESCE(MAX(p.position), 0) FROM Phase p WHERE p.level.id = :levelId")
    int findMaxPositionByLevelId(@Param("levelId") Long levelId);

    @Query("SELECT p.id FROM Phase p WHERE p.level.id = :levelId")
    List<Long> findAllIdsByLevelId(@Param("levelId") Long levelId);

    @Query("SELECT DISTINCT p FROM Phase p " +
           "JOIN FETCH p.level l " +
           "LEFT JOIN FETCH p.tasks t " +
           "LEFT JOIN FETCH t.priority " +
           "WHERE l.roadmap.id = :roadmapId ORDER BY p.position ASC")
    List<Phase> findAllPhasesWithTasksInRoadmap(@Param("roadmapId") Long roadmapId);

    @Query("SELECT DISTINCT p FROM Phase p " +
           "LEFT JOIN FETCH p.tasks t " +
           "LEFT JOIN FETCH t.priority " +
           "WHERE p.level.id = :levelId ORDER BY p.position ASC")
    List<Phase> findAllPhasesWithTasksInLevel(@Param("levelId") Long levelId);
}
