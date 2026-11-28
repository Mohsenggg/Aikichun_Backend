package com.aikichun.domain.roadmap.dto;

import com.aikichun.domain.check.dto.CheckDefinitionResponse;
import com.aikichun.domain.roadmap.entity.Task;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TaskResponse {
    private Long id;
    private Long phaseId;
    private PriorityTaskResponse priorityTask;
    private String code;
    private String name;
    private String description;
    private String link;
    private BigDecimal weight;
    private int position;
    private boolean active;

    @JsonProperty("isContainer")
    private boolean isContainer;

    @Builder.Default
    private List<CheckDefinitionResponse> checks = new ArrayList<>();

    @Builder.Default
    private List<SubtaskResponse> subtasks = new ArrayList<>();

    private Instant createdAt;
    private Instant updatedAt;

    @JsonProperty("isContainer")
    public boolean isContainer() {
        return isContainer;
    }

    @JsonProperty("isContainer")
    public void setContainer(boolean isContainer) {
        this.isContainer = isContainer;
    }

    public static TaskResponse fromEntity(
            Task task,
            boolean isContainer,
            List<CheckDefinitionResponse> checks,
            List<SubtaskResponse> subtasks) {
        if (task == null) return null;
        return TaskResponse.builder()
                .id(task.getId())
                .phaseId(task.getPhase() != null ? task.getPhase().getId() : null)
                .priorityTask(PriorityTaskResponse.fromEntity(task.getPriority()))
                .code(task.getCode())
                .name(task.getName())
                .description(task.getDescription())
                .link(task.getLink())
                .weight(task.getWeight())
                .position(task.getPosition())
                .active(task.isActive())
                .isContainer(isContainer)
                .checks(checks != null ? checks : new ArrayList<>())
                .subtasks(subtasks != null ? subtasks : new ArrayList<>())
                .createdAt(task.getCreatedAt())
                .updatedAt(task.getUpdatedAt())
                .build();
    }
}
