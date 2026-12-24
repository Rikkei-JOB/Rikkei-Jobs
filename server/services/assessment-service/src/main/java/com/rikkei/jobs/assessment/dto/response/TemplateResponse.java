package com.rikkei.jobs.assessment.dto.response;

import com.rikkei.jobs.assessment.entity.EvaluationContext;
import java.util.List;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Thông tin mẫu phiếu đánh giá kèm danh sách tiêu chí. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TemplateResponse {
    private UUID id;
    private String name;
    private String position;
    private String targetPositionCode;
    private EvaluationContext context;
    private boolean active;
    private List<CriterionResponse> criteria;
}
