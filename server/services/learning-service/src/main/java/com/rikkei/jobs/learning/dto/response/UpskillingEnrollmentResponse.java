package com.rikkei.jobs.learning.dto.response;

import com.rikkei.jobs.learning.entity.EnrollmentStatus;
import java.math.BigDecimal;

/** Ghi danh khoá học trong màn đào tạo bổ sung; {@code score} là {@code null} khi chưa có điểm. */
public record UpskillingEnrollmentResponse(
        CourseRefResponse course, int progress, BigDecimal score, EnrollmentStatus status) {
}
