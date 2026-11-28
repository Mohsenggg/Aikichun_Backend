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

    List<Phase> findByRoadmapIdOrderByPositionAsc(Long roadmapId);

    Optional<Phase> findByIdAndRoadmapId(Long id, Long roadmapId);

    @Query("SELECT COALESCE(MAX(p.position), 0) FROM Phase p WHERE p.roadmap.id = :roadmapId")
    int findMaxPositionByRoadmapId(@Param("roadmapId") Long roadmapId);

    @Query("SELECT DISTINCT p FROM Phase p " +
           "JOIN FETCH p.roadmap r " +
           "LEFT JOIN FETCH p.tasks t " +
           "LEFT JOIN FETCH t.priority " +
           "WHERE r.id = :roadmapId ORDER BY p.position ASC")
    List<Phase> findAllPhasesWithTasksInRoadmap(@Param("roadmapId") Long roadmapId);
}
