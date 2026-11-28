package com.aikichun.domain.check.repository;

import com.aikichun.domain.check.entity.CheckAssignment;
import com.aikichun.domain.roadmap.entity.Subtask;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface CheckAssignmentRepository extends JpaRepository<CheckAssignment, Long> {

    @Query("SELECT ca FROM CheckAssignment ca JOIN FETCH ca.checkDefinition cd WHERE ca.task.id = :taskId ORDER BY cd.name ASC")
    List<CheckAssignment> findByTaskIdWithDefinition(@Param("taskId") Long taskId);

    @Query("SELECT ca FROM CheckAssignment ca JOIN FETCH ca.checkDefinition cd WHERE ca.task.id IN :taskIds ORDER BY cd.name ASC")
    List<CheckAssignment> findByTaskIdInWithDefinition(@Param("taskIds") Collection<Long> taskIds);

    @Query("SELECT ca FROM CheckAssignment ca JOIN FETCH ca.checkDefinition cd WHERE ca.subtask.id = :subtaskId ORDER BY cd.name ASC")
    List<CheckAssignment> findBySubtaskIdWithDefinition(@Param("subtaskId") Long subtaskId);

    @Query("SELECT ca FROM CheckAssignment ca JOIN FETCH ca.checkDefinition cd WHERE ca.subtask.id IN :subtaskIds ORDER BY cd.name ASC")
    List<CheckAssignment> findBySubtaskIdInWithDefinition(@Param("subtaskIds") Collection<Long> subtaskIds);

    boolean existsByTaskId(Long taskId);

    boolean existsByTaskIdAndCheckDefinitionId(Long taskId, Long checkDefinitionId);

    boolean existsBySubtaskIdAndCheckDefinitionId(Long subtaskId, Long checkDefinitionId);

    boolean existsByCheckDefinitionId(Long checkDefinitionId);

    long countByCheckDefinitionId(Long checkDefinitionId);

    @Modifying(flushAutomatically = true)
    @Query("UPDATE CheckAssignment ca SET ca.task = null, ca.subtask = :subtask WHERE ca.task.id = :taskId")
    int migrateTaskAssignmentsToSubtask(@Param("taskId") Long taskId, @Param("subtask") Subtask subtask);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM CheckAssignment ca WHERE ca.task.id = :taskId")
    void deleteByTaskId(@Param("taskId") Long taskId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM CheckAssignment ca WHERE ca.subtask.id = :subtaskId")
    void deleteBySubtaskId(@Param("subtaskId") Long subtaskId);
}
