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
public class TraineeSubtaskResponse {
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

    private TraineeItemProgressResponse progress;

    @JsonProperty("isMain")
    public boolean isMain() {
        return isMain;
    }

    @JsonProperty("isMain")
    public void setMain(boolean isMain) {
        this.isMain = isMain;
    }
}
