package com.rikkei.jobs.profile.service.badge;

import com.rikkei.jobs.profile.service.badge.BadgeFacts.SkillFact;

import java.math.BigDecimal;

/**
 * Quy tắc huy hiệu theo ngưỡng điểm kỹ năng xác thực và số nguồn bằng chứng tối thiểu.
 *
 * @param skillCode mã kỹ năng viết hoa (ví dụ {@code JAVA})
 * @param minScore ngưỡng điểm tối thiểu (thang 0..100)
 * @param minSources số nguồn bằng chứng xác thực tối thiểu
 */
public record SkillScoreRule(String skillCode, BigDecimal minScore, int minSources) implements BadgeRule {

    @Override
    public boolean isMet(BadgeFacts facts) {
        if (facts == null || facts.skills() == null) {
            return false;
        }
        SkillFact fact = facts.skills().get(skillCode);
        return fact != null
                && fact.verifiedScore() != null
                && fact.verifiedScore().compareTo(minScore) >= 0
                && fact.sourceCount() >= minSources;
    }

    @Override
    public String describe() {
        return "Kỹ năng " + skillCode
                + " từ " + minScore.stripTrailingZeros().toPlainString()
                + " điểm trở lên, có ít nhất " + minSources + " nguồn xác thực";
    }
}
