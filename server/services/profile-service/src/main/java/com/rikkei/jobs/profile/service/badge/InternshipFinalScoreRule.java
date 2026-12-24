package com.rikkei.jobs.profile.service.badge;

import java.math.BigDecimal;

/**
 * Quy tắc huy hiệu theo điểm tổng kết kỳ thực tập IOC (thang 10).
 *
 * @param minScore ngưỡng điểm tổng kết thực tập tối thiểu (thang 0..10)
 */
public record InternshipFinalScoreRule(BigDecimal minScore) implements BadgeRule {

    @Override
    public boolean isMet(BadgeFacts facts) {
        if (facts == null || facts.internshipFinalScores() == null) {
            return false;
        }
        for (BigDecimal score : facts.internshipFinalScores()) {
            if (score != null && score.compareTo(minScore) >= 0) {
                return true;
            }
        }
        return false;
    }

    @Override
    public String describe() {
        return "Điểm tổng kết thực tập IOC từ "
                + minScore.stripTrailingZeros().toPlainString()
                + " trở lên (thang 10)";
    }
}
