package com.aikichun.domain.roadmap.dto;

import com.aikichun.domain.roadmap.entity.Level;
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
public class LevelResponse {
    private Long id;
    private Long roadmapId;
    private String roadmapName;
    private String name;
    private String description;
    private int position;
    private String link;
    private BigDecimal weight;
    private int phasesCount;
    private int tasksCount;

    @Builder.Default
    private List<PhaseResponse> phases = new ArrayList<>();

    private Instant createdAt;
    private Instant updatedAt;

    public static LevelResponse fromEntity(Level level) {
        return fromEntity(level, new ArrayList<>(), 0, 0);
    }

    public static LevelResponse fromEntity(Level level, List<PhaseResponse> phases, int phasesCount, int tasksCount) {
        if (level == null) return null;
        return LevelResponse.builder()
                .id(level.getId())
                .roadmapId(level.getRoadmap() != null ? level.getRoadmap().getId() : null)
                .roadmapName(level.getRoadmap() != null ? level.getRoadmap().getName() : null)
                .name(level.getName())
                .description(level.getDescription())
                .position(level.getPosition())
                .link(level.getLink())
                .weight(level.getWeight())
                .phasesCount(phasesCount)
                .tasksCount(tasksCount)
                .phases(phases != null ? phases : new ArrayList<>())
                .createdAt(level.getCreatedAt())
                .updatedAt(level.getUpdatedAt())
                .build();
    }
}
