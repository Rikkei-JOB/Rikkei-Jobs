package com.rikkei.jobs.assessment.config;

import java.time.Instant;

/** Ứng viên gửi tự đánh giá khi chưa đủ 7 ngày kể từ lần gửi gần nhất. */
public class SelfAssessmentTooSoonException extends RuntimeException {

    private static final String DEFAULT_MESSAGE = "Mỗi 7 ngày chỉ được tự đánh giá một lần.";

    private final Instant nextAllowedAt;

    public SelfAssessmentTooSoonException(Instant nextAllowedAt) {
        super(DEFAULT_MESSAGE);
        this.nextAllowedAt = nextAllowedAt;
    }

    public Instant getNextAllowedAt() {
        return nextAllowedAt;
    }
}
