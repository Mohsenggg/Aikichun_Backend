package com.aikichun.domain.roadmap.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TaskRequest {

    @NotNull(message = "Phase ID is required")
    private Long phaseId;

    private Long priorityId;

    @Size(max = 50, message = "Task code must not exceed 50 characters")
    private String code;

    @NotBlank(message = "Task name is required")
    @Size(max = 255, message = "Task name must not exceed 255 characters")
    private String name;

    private String description;

    @Size(max = 500, message = "Link must not exceed 500 characters")
    private String link;

    @DecimalMin(value = "0.01", message = "Task weight must be greater than zero")
    @Builder.Default
    private BigDecimal weight = BigDecimal.valueOf(10.00);

    private Integer position;

    @Builder.Default
    private Boolean active = true;

    private List<Long> checkDefinitionIds;
}
