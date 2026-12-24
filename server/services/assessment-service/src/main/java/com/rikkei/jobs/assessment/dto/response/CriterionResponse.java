package com.rikkei.jobs.assessment.dto.response;

import java.math.BigDecimal;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Thông tin một tiêu chí trong mẫu phiếu đánh giá. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CriterionResponse {
    private UUID id;
    private String skillCode;
    private String description;
    private BigDecimal weight;
}
