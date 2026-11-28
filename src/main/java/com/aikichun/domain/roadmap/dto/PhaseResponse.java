package com.aikichun.domain.roadmap.dto;

import com.aikichun.domain.roadmap.entity.Phase;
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
public class PhaseResponse {
    private Long id;
    private Long roadmapId;
    private String name;
    private String description;
    private int position;
    private String link;
    private BigDecimal weight;
    @Builder.Default
    private List<TaskResponse> tasks = new ArrayList<>();
    private Instant createdAt;
    private Instant updatedAt;

    public static PhaseResponse fromEntity(Phase phase) {
        return fromEntity(phase, new ArrayList<>());
    }

    public static PhaseResponse fromEntity(Phase phase, List<TaskResponse> tasks) {
        if (phase == null) return null;
        return PhaseResponse.builder()
                .id(phase.getId())
                .roadmapId(phase.getRoadmap() != null ? phase.getRoadmap().getId() : null)
                .name(phase.getName())
                .description(phase.getDescription())
                .position(phase.getPosition())
                .link(phase.getLink())
                .weight(phase.getWeight())
                .tasks(tasks != null ? tasks : new ArrayList<>())
                .createdAt(phase.getCreatedAt())
                .updatedAt(phase.getUpdatedAt())
                .build();
    }
}
