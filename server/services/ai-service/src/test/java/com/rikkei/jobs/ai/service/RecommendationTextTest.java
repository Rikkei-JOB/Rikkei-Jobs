package com.rikkei.jobs.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.ai.client.CompanyMatchClient.JobMatch;
import com.rikkei.jobs.ai.client.CompanyMatchClient.SkillMatch;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class RecommendationTextTest {

    private static JobMatch match(List<SkillMatch> met, List<SkillMatch> missing) {
        return new JobMatch(null, "t", null, null, null, null, 80, false, met, missing, "fp");
    }

    private static final SkillMatch JAVA = new SkillMatch("Java", true, 70, new BigDecimal("80"));
    private static final SkillMatch SQL = new SkillMatch("SQL", true, 90, new BigDecimal("60"));

    @Test
    void limitWordsCutsAt60() {
        String long70 = "từ ".repeat(70);
        assertThat(RecommendationText.limitWords(long70).split("\\s+")).hasSize(60);
        assertThat(RecommendationText.limitWords(" ngắn gọn ")).isEqualTo("ngắn gọn");
    }

    @Test
    void fallbackCoversAllCases() {
        assertThat(RecommendationText.fallback(match(List.of(JAVA), List.of())))
                .isEqualTo("Bạn đạt đủ 1/1 kỹ năng JD yêu cầu: Java.");
        assertThat(RecommendationText.fallback(match(List.of(), List.of(SQL))))
                .isEqualTo("Bạn chưa đạt kỹ năng nào JD yêu cầu. Cần bổ sung: SQL.");
        assertThat(RecommendationText.fallback(match(List.of(), List.of())))
                .isEqualTo("Vị trí này chưa khai báo kỹ năng yêu cầu; điểm khớp 80%.");
    }
}
