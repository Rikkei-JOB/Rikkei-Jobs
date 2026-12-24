package com.rikkei.jobs.learning.util;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;

/**
 * Đổi điểm khoá học của LMS (thang 0..10) sang thang 100. Lớp thuần Java, không phụ thuộc Spring.
 */
public final class CourseScore {

    private static final BigDecimal MAX_LMS_SCORE = BigDecimal.TEN;

    private CourseScore() {
    }

    /**
     * @param lmsScore điểm của LMS (0..10), có thể null
     * @return điểm thang 100 (2 chữ số thập phân, HALF_UP); rỗng nếu null hoặc ngoài [0, 10]
     */
    public static Optional<BigDecimal> fromLms(BigDecimal lmsScore) {
        if (lmsScore == null
                || lmsScore.compareTo(BigDecimal.ZERO) < 0
                || lmsScore.compareTo(MAX_LMS_SCORE) > 0) {
            return Optional.empty();
        }
        return Optional.of(lmsScore.multiply(BigDecimal.TEN).setScale(2, RoundingMode.HALF_UP));
    }
}
