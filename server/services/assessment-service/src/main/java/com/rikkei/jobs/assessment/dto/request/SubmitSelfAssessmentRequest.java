package com.rikkei.jobs.assessment.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;

/** Yêu cầu gửi bản tự đánh giá kỹ năng của ứng viên. */
public record SubmitSelfAssessmentRequest(
        @NotNull(message = "Chọn mẫu đánh giá")
        UUID templateId,

        @NotEmpty(message = "Cần ít nhất 1 kỹ năng")
        List<@Valid SelfAssessmentScoreRequest> scores) {
}
