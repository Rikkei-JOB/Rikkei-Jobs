package com.rikkei.jobs.learning.entity;

import java.math.BigDecimal;

/** Bậc năng lực của kỹ năng, khai báo theo thứ tự tăng dần của bậc. */
public enum SkillLevel {
    /** Cơ bản. */
    BASIC,
    /** Khá. */
    FAIR,
    /** Tốt. */
    GOOD,
    /** Xuất sắc. */
    EXCELLENT;

    private static final BigDecimal FAIR_FROM = new BigDecimal("40");
    private static final BigDecimal GOOD_FROM = new BigDecimal("70");
    private static final BigDecimal EXCELLENT_FROM = new BigDecimal("85");
    private static final BigDecimal MAX_SCORE = new BigDecimal("100");

    /**
     * Phân bậc theo điểm thang 100, không làm tròn trước khi so:
     * dưới 40 là BASIC, từ 40 đến dưới 70 là FAIR, từ 70 đến dưới 85 là GOOD, từ 85 đến 100 là EXCELLENT.
     *
     * @throws IllegalArgumentException khi điểm null hoặc ngoài khoảng 0..100
     */
    public static SkillLevel fromScore(BigDecimal score) {
        if (score == null || score.signum() < 0 || score.compareTo(MAX_SCORE) > 0) {
            throw new IllegalArgumentException("Điểm kỹ năng phải nằm trong khoảng từ 0 đến 100");
        }
        if (score.compareTo(FAIR_FROM) < 0) {
            return BASIC;
        }
        if (score.compareTo(GOOD_FROM) < 0) {
            return FAIR;
        }
        if (score.compareTo(EXCELLENT_FROM) < 0) {
            return GOOD;
        }
        return EXCELLENT;
    }

    /**
     * Phân bậc khoan dung cho điểm đến từ phân tích khoảng thiếu: điểm null hoặc dưới 0 coi là
     * {@link #BASIC}, điểm trên 100 coi là {@link #EXCELLENT}, còn lại theo {@link #fromScore}.
     * Dùng cho gợi ý khoá học để một điểm bất thường không làm hỏng cả phản hồi (tránh 500).
     */
    public static SkillLevel fromScoreLenient(BigDecimal score) {
        if (score == null || score.signum() < 0) {
            return BASIC;
        }
        if (score.compareTo(MAX_SCORE) > 0) {
            return EXCELLENT;
        }
        return fromScore(score);
    }
}
