package com.rikkei.jobs.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.ai.client.CompanyMatchClient.JobMatch;
import com.rikkei.jobs.ai.client.CompanyMatchClient.SkillMatch;
import com.rikkei.jobs.ai.client.MockAiClient;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Mock đọc đúng prompt thật của RecommendationText, nên đổi mẫu prompt mà quên mock thì test này hỏng. */
class MockAiClientTest {

    private final MockAiClient mock = new MockAiClient();

    private static String prompt(int score, List<SkillMatch> met, List<SkillMatch> missing) {
        return RecommendationText.prompt(new JobMatch(null, "t", null, null, null, null, score, false, met, missing, "fp"));
    }

    @Test
    void differentMatchesGetDifferentSentences() {
        String high = mock.complete(prompt(83,
                List.of(new SkillMatch("Java", true, 80, new BigDecimal("82")), new SkillMatch("Git", false, 60, new BigDecimal("90"))),
                List.of(new SkillMatch("SQL", true, 90, new BigDecimal("81")), new SkillMatch("Docker", false, 50, null))));
        String low = mock.complete(prompt(0, List.of(),
                List.of(new SkillMatch("Kiểm thử phần mềm", true, 50, null))));
        String full = mock.complete(prompt(100,
                List.of(new SkillMatch("Java", true, 60, new BigDecimal("82"))), List.of()));

        assertThat(high).isEqualTo("[Mock] Vị trí này khá phù hợp với bạn (khớp 83%). Điểm mạnh: Java, Git. "
                + "Cần bổ sung: SQL, Docker.");
        assertThat(low).isEqualTo("[Mock] Vị trí này hiện chưa phù hợp lắm với bạn (khớp 0%). "
                + "Cần bổ sung: Kiểm thử phần mềm.");
        assertThat(full).isEqualTo("[Mock] Vị trí này khá phù hợp với bạn (khớp 100%). Điểm mạnh: Java. "
                + "Bạn đã đạt đủ mức JD yêu cầu.");
    }

    @Test
    void unknownPromptGetsFixedSentence() {
        assertThat(mock.complete("xin chào")).isEqualTo(MockAiClient.RESPONSE);
    }
}
