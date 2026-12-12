package com.rikkei.jobs.assessment.dto.response;

import java.time.Instant;
import java.util.UUID;

/** Phản hồi khi ứng viên gửi bản tự đánh giá thành công. */
public record SelfAssessmentCreatedResponse(
        UUID id,
        UUID templateId,
        Instant submittedAt,
        Instant nextAllowedAt) {
}
