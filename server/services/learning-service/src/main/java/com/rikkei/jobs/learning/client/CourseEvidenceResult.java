package com.rikkei.jobs.learning.client;

import java.math.BigDecimal;

/** Kết quả ghi bằng chứng; {@code verifiedScore} là {@code null} khi kỹ năng chưa có điểm xác minh. */
public record CourseEvidenceResult(String sourceRef, BigDecimal verifiedScore) {
}
