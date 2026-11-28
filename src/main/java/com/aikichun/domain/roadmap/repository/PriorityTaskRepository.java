package com.aikichun.domain.roadmap.repository;

import com.aikichun.domain.roadmap.entity.PriorityTask;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface PriorityTaskRepository extends JpaRepository<PriorityTask, Long> {
    List<PriorityTask> findAllByOrderByNameAsc();
    boolean existsByNameIgnoreCase(String name);
}
