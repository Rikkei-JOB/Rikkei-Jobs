package com.rikkei.jobs.learning.dto.response;

import com.rikkei.jobs.learning.entity.EnrollmentStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Tóm tắt ghi danh khoá học của ứng viên.
 * {@code score} (thang 100) và {@code completedAt} là {@code null} khi chưa có.
 */
public record EnrollmentSummaryResponse(
        UUID skillId,
        EnrollmentStatus status,
        int progress,
        BigDecimal score,
        Instant enrolledAt,
        Instant completedAt) {
}
