package com.aikichun.domain.roadmap.dto;

import com.aikichun.domain.check.dto.CheckDefinitionResponse;
import com.aikichun.domain.roadmap.entity.Subtask;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SubtaskResponse {
    private Long id;
    private Long taskId;
    private String code;
    private String title;
    private String description;
    private String link;
    private BigDecimal weight;
    private int position;

    @JsonProperty("isMain")
    private boolean isMain;

    private boolean active;

    @Builder.Default
    private List<CheckDefinitionResponse> checks = new ArrayList<>();

    private Instant createdAt;
    private Instant updatedAt;

    @JsonProperty("isMain")
    public boolean isMain() {
        return isMain;
    }

    @JsonProperty("isMain")
    public void setMain(boolean isMain) {
        this.isMain = isMain;
    }

    public static SubtaskResponse fromEntity(Subtask subtask) {
        return fromEntity(subtask, Collections.emptyList());
    }

    public static SubtaskResponse fromEntity(Subtask subtask, List<CheckDefinitionResponse> checks) {
        if (subtask == null) return null;
        return SubtaskResponse.builder()
                .id(subtask.getId())
                .taskId(subtask.getTask() != null ? subtask.getTask().getId() : null)
                .code(subtask.getCode())
                .title(subtask.getTitle())
                .description(subtask.getDescription())
                .link(subtask.getLink())
                .weight(subtask.getWeight())
                .position(subtask.getPosition())
                .isMain(subtask.isMain())
                .active(subtask.isActive())
                .checks(checks != null ? checks : new ArrayList<>())
                .createdAt(subtask.getCreatedAt())
                .updatedAt(subtask.getUpdatedAt())
                .build();
    }
}
