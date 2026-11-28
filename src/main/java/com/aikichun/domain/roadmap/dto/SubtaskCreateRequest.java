package com.aikichun.domain.roadmap.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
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
public class SubtaskCreateRequest {

    @Size(max = 50, message = "Subtask code must not exceed 50 characters")
    private String code;

    @NotBlank(message = "Subtask title is required")
    @Size(max = 255, message = "Subtask title must not exceed 255 characters")
    private String title;

    private String description;

    @Size(max = 500, message = "Link must not exceed 500 characters")
    private String link;

    @DecimalMin(value = "0.01", message = "Subtask weight must be greater than zero")
    @Builder.Default
    private BigDecimal weight = BigDecimal.valueOf(10.00);

    private Integer position;

    @Builder.Default
    private Boolean isMain = false;

    @Builder.Default
    private Boolean active = true;

    private List<Long> checkDefinitionIds;
}
