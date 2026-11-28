package com.aikichun.domain.roadmap.controller;

import com.aikichun.domain.roadmap.dto.LevelReorderRequest;
import com.aikichun.domain.roadmap.dto.LevelRequest;
import com.aikichun.domain.roadmap.dto.LevelResponse;
import com.aikichun.domain.roadmap.dto.PhaseReorderRequest;
import com.aikichun.domain.roadmap.dto.PhaseRequest;
import com.aikichun.domain.roadmap.dto.PhaseResponse;
import com.aikichun.domain.roadmap.dto.PriorityTaskRequest;
import com.aikichun.domain.roadmap.dto.PriorityTaskResponse;
import com.aikichun.domain.roadmap.dto.RoadmapHierarchyResponse;
import com.aikichun.domain.roadmap.dto.RoadmapRequest;
import com.aikichun.domain.roadmap.dto.SubtaskCreateRequest;
import com.aikichun.domain.roadmap.dto.SubtaskMoveRequest;
import com.aikichun.domain.roadmap.dto.SubtaskReorderRequest;
import com.aikichun.domain.roadmap.dto.SubtaskResponse;
import com.aikichun.domain.roadmap.dto.SubtaskUpdateRequest;
import com.aikichun.domain.roadmap.dto.TaskReorderRequest;
import com.aikichun.domain.roadmap.dto.TaskRequest;
import com.aikichun.domain.roadmap.dto.TaskResponse;
import com.aikichun.domain.roadmap.dto.WeightRequest;
import com.aikichun.domain.roadmap.service.LevelService;
import com.aikichun.domain.roadmap.service.PhaseService;
import com.aikichun.domain.roadmap.service.PriorityTaskService;
import com.aikichun.domain.roadmap.service.RoadmapService;
import com.aikichun.domain.roadmap.service.SubtaskService;
import com.aikichun.domain.roadmap.service.TaskService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/coach")
@RequiredArgsConstructor
public class CoachRoadmapController {

    private final RoadmapService roadmapService;
    private final LevelService levelService;
    private final PhaseService phaseService;
    private final PriorityTaskService priorityTaskService;
    private final TaskService taskService;
    private final SubtaskService subtaskService;

    // --- Full Roadmap ---

    @GetMapping("/roadmap")
    public ResponseEntity<RoadmapHierarchyResponse> getCoachRoadmap(
            @RequestParam(defaultValue = "true") boolean includeInactive) {
        return ResponseEntity.ok(roadmapService.getCoachRoadmapHierarchy(includeInactive));
    }

    @PutMapping("/roadmap/{id}")
    public ResponseEntity<RoadmapHierarchyResponse> updateRoadmap(
            @PathVariable Long id,
            @Valid @RequestBody RoadmapRequest request) {
        return ResponseEntity.ok(roadmapService.updateRoadmap(id, request));
    }

    // --- Levels ---

    @GetMapping("/levels")
    public ResponseEntity<List<LevelResponse>> getAllLevels() {
        return ResponseEntity.ok(levelService.getAllLevels());
    }

    @GetMapping("/levels/{levelId}")
    public ResponseEntity<LevelResponse> getCoachLevelBuilder(
            @PathVariable Long levelId,
            @RequestParam(defaultValue = "true") boolean includeInactive) {
        return ResponseEntity.ok(roadmapService.getCoachLevelHierarchy(levelId, includeInactive));
    }

    @PostMapping("/levels")
    public ResponseEntity<LevelResponse> createLevel(@Valid @RequestBody LevelRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(levelService.createLevel(request));
    }

    @PutMapping("/levels/{id}")
    public ResponseEntity<LevelResponse> updateLevel(
            @PathVariable Long id,
            @Valid @RequestBody LevelRequest request) {
        return ResponseEntity.ok(levelService.updateLevel(id, request));
    }

    @PatchMapping("/levels/{id}/weight")
    public ResponseEntity<LevelResponse> updateLevelWeight(
            @PathVariable Long id,
            @Valid @RequestBody WeightRequest request) {
        return ResponseEntity.ok(levelService.updateLevelWeight(id, request.getWeight()));
    }

    @DeleteMapping("/levels/{id}")
    public ResponseEntity<Void> deleteLevel(@PathVariable Long id) {
        levelService.deleteLevel(id);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/levels/reorder")
    public ResponseEntity<List<LevelResponse>> reorderLevels(
            @Valid @RequestBody List<LevelReorderRequest> requests) {
        return ResponseEntity.ok(levelService.reorderLevels(requests));
    }

    // --- Phases ---

    @PostMapping("/phases")
    public ResponseEntity<PhaseResponse> createPhase(@Valid @RequestBody PhaseRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(phaseService.createPhase(request));
    }

    @PutMapping("/phases/{id}")
    public ResponseEntity<PhaseResponse> updatePhase(
            @PathVariable Long id,
            @Valid @RequestBody PhaseRequest request) {
        return ResponseEntity.ok(phaseService.updatePhase(id, request));
    }

    @PatchMapping("/phases/{id}/weight")
    public ResponseEntity<PhaseResponse> updatePhaseWeight(
            @PathVariable Long id,
            @Valid @RequestBody WeightRequest request) {
        return ResponseEntity.ok(phaseService.updatePhaseWeight(id, request.getWeight()));
    }

    @DeleteMapping("/phases/{id}")
    public ResponseEntity<Void> deletePhase(@PathVariable Long id) {
        phaseService.deletePhase(id);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/levels/{levelId}/phases/reorder")
    public ResponseEntity<List<PhaseResponse>> reorderPhases(
            @PathVariable Long levelId,
            @Valid @RequestBody List<PhaseReorderRequest> requests) {
        return ResponseEntity.ok(phaseService.reorderPhases(levelId, requests));
    }

    // --- Priority Tasks (Reusable Classification Labels) ---

    @GetMapping("/priority-tasks")
    public ResponseEntity<List<PriorityTaskResponse>> getAllPriorityTasks() {
        return ResponseEntity.ok(priorityTaskService.getAllPriorityTasks());
    }

    @PostMapping("/priority-tasks")
    public ResponseEntity<PriorityTaskResponse> createPriorityTask(
            @Valid @RequestBody PriorityTaskRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(priorityTaskService.createPriorityTask(request));
    }

    @PutMapping("/priority-tasks/{id}")
    public ResponseEntity<PriorityTaskResponse> updatePriorityTask(
            @PathVariable Long id,
            @Valid @RequestBody PriorityTaskRequest request) {
        return ResponseEntity.ok(priorityTaskService.updatePriorityTask(id, request));
    }

    @DeleteMapping("/priority-tasks/{id}")
    public ResponseEntity<Void> deletePriorityTask(@PathVariable Long id) {
        priorityTaskService.deletePriorityTask(id);
        return ResponseEntity.noContent().build();
    }

    // --- Tasks ---

    @GetMapping("/tasks/{id}")
    public ResponseEntity<TaskResponse> getTask(@PathVariable Long id) {
        return ResponseEntity.ok(taskService.getTask(id));
    }

    @PostMapping("/tasks")
    public ResponseEntity<TaskResponse> createTask(@Valid @RequestBody TaskRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(taskService.createTask(request));
    }

    @PutMapping("/tasks/{id}")
    public ResponseEntity<TaskResponse> updateTask(
            @PathVariable Long id,
            @Valid @RequestBody TaskRequest request) {
        return ResponseEntity.ok(taskService.updateTask(id, request));
    }

    @PatchMapping("/tasks/{id}/weight")
    public ResponseEntity<TaskResponse> updateTaskWeight(
            @PathVariable Long id,
            @Valid @RequestBody WeightRequest request) {
        return ResponseEntity.ok(taskService.updateTaskWeight(id, request.getWeight()));
    }

    @PatchMapping("/tasks/{id}/deactivate")
    public ResponseEntity<TaskResponse> deactivateTask(@PathVariable Long id) {
        return ResponseEntity.ok(taskService.deactivateTask(id));
    }

    @DeleteMapping("/tasks/{id}")
    public ResponseEntity<Void> deleteTask(@PathVariable Long id) {
        taskService.deleteTask(id);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/tasks/reorder")
    public ResponseEntity<List<TaskResponse>> reorderTasks(
            @Valid @RequestBody List<TaskReorderRequest> requests) {
        return ResponseEntity.ok(taskService.reorderTasks(requests));
    }

    // --- Subtasks (1:N directly owned by Task) ---

    @PostMapping("/tasks/{taskId}/subtasks")
    public ResponseEntity<SubtaskResponse> createSubtask(
            @PathVariable Long taskId,
            @Valid @RequestBody SubtaskCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(subtaskService.createSubtask(taskId, request));
    }

    @PutMapping("/subtasks/{id}")
    public ResponseEntity<SubtaskResponse> updateSubtask(
            @PathVariable Long id,
            @Valid @RequestBody SubtaskUpdateRequest request) {
        return ResponseEntity.ok(subtaskService.updateSubtask(id, request));
    }

    @PatchMapping("/subtasks/{id}/weight")
    public ResponseEntity<SubtaskResponse> updateSubtaskWeight(
            @PathVariable Long id,
            @Valid @RequestBody WeightRequest request) {
        return ResponseEntity.ok(subtaskService.updateSubtaskWeight(id, request.getWeight()));
    }

    @PatchMapping("/subtasks/{id}/deactivate")
    public ResponseEntity<SubtaskResponse> deactivateSubtask(@PathVariable Long id) {
        return ResponseEntity.ok(subtaskService.deactivateSubtask(id));
    }

    @DeleteMapping("/subtasks/{id}")
    public ResponseEntity<Void> deleteSubtask(@PathVariable Long id) {
        subtaskService.deleteSubtask(id);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/tasks/{taskId}/subtasks/reorder")
    public ResponseEntity<List<SubtaskResponse>> reorderSubtasks(
            @PathVariable Long taskId,
            @Valid @RequestBody List<SubtaskReorderRequest> requests) {
        return ResponseEntity.ok(subtaskService.reorderSubtasks(taskId, requests));
    }

    @PutMapping("/subtasks/{id}/move")
    public ResponseEntity<SubtaskResponse> moveSubtask(
            @PathVariable Long id,
            @Valid @RequestBody SubtaskMoveRequest request) {
        return ResponseEntity.ok(subtaskService.moveSubtask(id, request));
    }

    @PutMapping("/subtasks/{id}/main")
    public ResponseEntity<SubtaskResponse> setMainSubtask(@PathVariable Long id) {
        return ResponseEntity.ok(subtaskService.setMainSubtask(id));
    }

    @DeleteMapping("/tasks/{taskId}/main-subtask")
    public ResponseEntity<Void> removeMainSubtask(@PathVariable Long taskId) {
        subtaskService.removeMainSubtask(taskId);
        return ResponseEntity.noContent().build();
    }
}
