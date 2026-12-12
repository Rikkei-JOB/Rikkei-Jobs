package com.rikkei.jobs.learning.client;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Bằng chứng một khoá học LMS đã hoàn thành, ghi sang profile-service.
 * {@code sourceRef} bắt đầu bằng {@code DT02:}; {@code score} đã ở thang 100.
 */
public record CourseEvidence(String sourceRef, UUID skillId, String title, BigDecimal score, Instant recordedAt) {
}
