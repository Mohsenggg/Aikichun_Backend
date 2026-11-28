package com.aikichun.domain.roadmap.dto;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SubtaskReorderRequest {

    @NotNull(message = "Subtask ID is required")
    private Long subtaskId;

    @NotNull(message = "Position is required")
    private Integer position;
}
