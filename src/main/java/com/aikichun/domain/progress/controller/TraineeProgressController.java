package com.aikichun.domain.progress.controller;

import com.aikichun.Security.UserPrincipal;
import com.aikichun.common.exception.BusinessRuleException;
import com.aikichun.domain.progress.dto.CompetencyUpdateRequest;
import com.aikichun.domain.progress.dto.TraineeCheckProgressRequest;
import com.aikichun.domain.progress.dto.TraineeItemProgressResponse;
import com.aikichun.domain.progress.service.TraineeProgressService;
import com.aikichun.user.entites.Role;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/trainee/{traineeId}")
@RequiredArgsConstructor
public class TraineeProgressController {

    private final TraineeProgressService traineeProgressService;

    // --- Leaf Task Progress ---

    @GetMapping("/tasks/{taskId}/progress")
    public ResponseEntity<TraineeItemProgressResponse> getTaskProgress(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID traineeId,
            @PathVariable Long taskId) {
        assertAccess(principal, traineeId, false);
        return ResponseEntity.ok(traineeProgressService.getTaskProgress(traineeId, taskId));
    }

    @PutMapping("/tasks/{taskId}/checks/{checkDefinitionId}")
    public ResponseEntity<TraineeItemProgressResponse> toggleTaskCheckProgress(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID traineeId,
            @PathVariable Long taskId,
            @PathVariable Long checkDefinitionId,
            @Valid @RequestBody TraineeCheckProgressRequest request) {
        assertAccess(principal, traineeId, true);
        boolean isAdmin = principal != null && principal.getRole() == Role.ADMIN;
        return ResponseEntity.ok(traineeProgressService.toggleTaskCheckProgress(
                traineeId, taskId, checkDefinitionId, request.getCompleted(), isAdmin));
    }

    // --- Subtask Progress ---

    @GetMapping("/subtasks/{subtaskId}/progress")
    public ResponseEntity<TraineeItemProgressResponse> getSubtaskProgress(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID traineeId,
            @PathVariable Long subtaskId) {
        assertAccess(principal, traineeId, false);
        return ResponseEntity.ok(traineeProgressService.getSubtaskProgress(traineeId, subtaskId));
    }

    @PutMapping("/subtasks/{subtaskId}/checks/{checkDefinitionId}")
    public ResponseEntity<TraineeItemProgressResponse> toggleSubtaskCheckProgress(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID traineeId,
            @PathVariable Long subtaskId,
            @PathVariable Long checkDefinitionId,
            @Valid @RequestBody TraineeCheckProgressRequest request) {
        assertAccess(principal, traineeId, true);
        boolean isAdmin = principal != null && principal.getRole() == Role.ADMIN;
        return ResponseEntity.ok(traineeProgressService.toggleSubtaskCheckProgress(
                traineeId, subtaskId, checkDefinitionId, request.getCompleted(), isAdmin));
    }

    @PutMapping("/subtasks/{subtaskId}/competency")
    public ResponseEntity<TraineeItemProgressResponse> updateCompetencyProgress(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID traineeId,
            @PathVariable Long subtaskId,
            @Valid @RequestBody CompetencyUpdateRequest request) {
        assertAccess(principal, traineeId, true);
        return ResponseEntity.ok(traineeProgressService.updateCompetencyProgress(traineeId, subtaskId, request));
    }

    private void assertAccess(UserPrincipal principal, UUID traineeId, boolean isModification) {
        if (principal == null) {
            return;
        }
        if (principal.getRole() != Role.ADMIN && !principal.getId().equals(traineeId)) {
            throw new AccessDeniedException("Access denied: You cannot view or modify another trainee's data.");
        }
        if (isModification && principal.getRole() != Role.ADMIN) {
            if (!principal.isSubscriptionActive(LocalDate.now())) {
                throw new BusinessRuleException("Subscription is inactive or expired. Please renew to record progress.");
            }
        }
    }
}
