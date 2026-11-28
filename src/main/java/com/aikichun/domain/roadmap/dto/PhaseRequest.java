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

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PhaseRequest {

    @NotNull(message = "Level ID is required")
    private Long levelId;

    @NotBlank(message = "Phase name is required")
    @Size(max = 150, message = "Phase name must not exceed 150 characters")
    private String name;

    private String description;

    private Integer position;

    @Size(max = 500, message = "Link must not exceed 500 characters")
    private String link;

    @DecimalMin(value = "0.01", message = "Phase weight must be greater than zero")
    @Builder.Default
    private BigDecimal weight = BigDecimal.valueOf(10.00);
}
