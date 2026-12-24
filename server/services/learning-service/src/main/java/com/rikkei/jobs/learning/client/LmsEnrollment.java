package com.rikkei.jobs.learning.client;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Bản ghi ghi danh khoá học từ hệ thống LMS.
 * Trường {@code score} giữ nguyên thang điểm 0..10 của LMS và có thể là {@code null} khi chưa có điểm.
 */
public record LmsEnrollment(
        String lmsUserId,
        String courseId,
        int progress,
        BigDecimal score,
        String status,
        Instant enrolledAt) {
}
