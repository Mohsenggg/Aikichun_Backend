package com.aikichun.domain.roadmap.dto;

import com.aikichun.domain.check.dto.CheckDefinitionResponse;
import com.aikichun.domain.progress.dto.TraineeItemProgressResponse;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TraineeTaskResponse {
    private Long id;
    private Long phaseId;
    private PriorityTaskResponse priorityTask;
    private String code;
    private String name;
    private String description;
    private String link;
    private BigDecimal weight;
    private int position;
    private BigDecimal progressPercentage;
    private BigDecimal percentageOfPhase;

    @JsonProperty("isContainer")
    private boolean isContainer;

    @Builder.Default
    private List<CheckDefinitionResponse> checks = new ArrayList<>();

    private TraineeItemProgressResponse progress;

    @Builder.Default
    private List<TraineeSubtaskResponse> subtasks = new ArrayList<>();

    @JsonProperty("isContainer")
    public boolean isContainer() {
        return isContainer;
    }

    @JsonProperty("isContainer")
    public void setContainer(boolean isContainer) {
        this.isContainer = isContainer;
    }
}
