package com.rikkei.jobs.learning.dto.response;

import com.rikkei.jobs.learning.entity.EnrollmentStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Thông tin ghi danh khoá học của ứng viên trả về cho client.
 * {@code score} (thang 100) và {@code completedAt} là {@code null} khi chưa có;
 * {@code evidenceSynced} cho biết bằng chứng học tập đã được đồng bộ sang profile-service hay chưa.
 */
public record EnrollmentResponse(
        UUID id,
        String lmsCourseId,
        String courseName,
        UUID skillId,
        EnrollmentStatus status,
        int progress,
        BigDecimal score,
        Instant enrolledAt,
        Instant completedAt,
        boolean evidenceSynced) {
}
