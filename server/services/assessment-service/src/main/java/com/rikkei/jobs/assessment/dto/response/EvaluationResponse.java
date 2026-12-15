package com.rikkei.jobs.assessment.dto.response;

import com.rikkei.jobs.assessment.entity.EvaluationContext;
import com.rikkei.jobs.assessment.entity.EvaluationStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Thông tin chi tiết một phiếu đánh giá kèm danh sách điểm theo tiêu chí. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EvaluationResponse {

    private UUID id;
    private UUID templateId;
    private UUID userId;
    private UUID batchId;
    private UUID mentorId;
    private EvaluationContext context;
    private EvaluationStatus status;
    private String overallComment;
    private Instant submittedAt;
    private List<ScoreResponse> scores;
    private List<CriterionResponse> criteria;

    public record CriterionResponse(UUID criterionId, String skillCode, String description, BigDecimal weight) {}

    /** Điểm một tiêu chí kèm thông tin kỹ năng và trọng số từ mẫu phiếu. */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ScoreResponse {
        private UUID criterionId;
        private String skillCode;
        private String description;
        private Integer score;
        private String comment;
        private BigDecimal weight;
    }
}
