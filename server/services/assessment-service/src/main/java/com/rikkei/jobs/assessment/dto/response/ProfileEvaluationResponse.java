package com.rikkei.jobs.assessment.dto.response;

import com.rikkei.jobs.assessment.entity.EvaluationContext;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Một phiếu đánh giá đã gửi (SUBMITTED) hiển thị trong hồ sơ ứng viên. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProfileEvaluationResponse {
    private UUID evaluationId;
    private UUID mentorId;
    private EvaluationContext context;
    private Instant submittedAt;
    private String templateName;
    private String overallComment;
    private List<ScoreItem> scores;

    /** Điểm của một tiêu chí. */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ScoreItem {
        private String skillCode;
        private String description;
        private int score;
        private BigDecimal weight;
        private String comment;
    }
}
