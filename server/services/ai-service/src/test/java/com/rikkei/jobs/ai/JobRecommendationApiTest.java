package com.rikkei.jobs.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.ai.client.AiClient;
import com.rikkei.jobs.ai.client.AiReply;
import com.rikkei.jobs.ai.client.CompanyMatchClient;
import com.rikkei.jobs.ai.client.CompanyMatchClient.Company;
import com.rikkei.jobs.ai.client.CompanyMatchClient.JobMatch;
import com.rikkei.jobs.ai.client.CompanyMatchClient.SkillMatch;
import com.rikkei.jobs.ai.repository.AiConfigRepository;
import com.rikkei.jobs.ai.repository.AiUsageRepository;
import com.rikkei.jobs.ai.repository.JobRecommendationRepository;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:ai;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "app.jwt.secret=test_secret_test_secret_test_secret_test_secret",
    "app.ai.provider=mock",
    "app.ai.timeout-seconds=1"
})
@AutoConfigureMockMvc
class JobRecommendationApiTest {

    private static final UUID CANDIDATE = UUID.randomUUID();

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired JobRecommendationRepository repository;
    @Autowired AiUsageRepository usage;
    @Autowired AiConfigRepository config;
    @MockBean CompanyMatchClient companyMatches;
    @SpyBean AiClient aiClient;

    private List<JobMatch> matches;

    @BeforeEach
    void setUp() {
        repository.deleteAll();
        usage.deleteAll();
        config.deleteAll();
        reset(aiClient);
        matches = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            matches.add(match(95 - i * 10, "fp" + i));
        }
        when(companyMatches.topMatches(anyInt(), anyString())).thenAnswer(inv -> List.copyOf(matches));
    }

    private static JobMatch match(int score, String fingerprint) {
        return new JobMatch(UUID.randomUUID(), "Java Developer " + score, "Hà Nội", "HYBRID", LocalDate.now().plusDays(30),
                new Company(UUID.randomUUID(), "Công ty ABC", null), score, false,
                List.of(new SkillMatch("Java", true, 70, new BigDecimal("82.06"))),
                List.of(new SkillMatch("Docker", false, 50, null)), fingerprint);
    }

    private ResultActions call(String query) throws Exception {
        return mvc.perform(get("/me/job-recommendations" + query)
                .header("Authorization", "Bearer " + jwt.generateJwtToken(CANDIDATE, Role.CANDIDATE, null)));
    }

    @Test
    void mockProviderRunsFullFlowInMatchOrder() throws Exception {
        call("")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(6))
                .andExpect(jsonPath("$[0].score").value(95))
                .andExpect(jsonPath("$[1].score").value(85))
                .andExpect(jsonPath("$[5].score").value(45))
                .andExpect(jsonPath("$[0].jobId").value(matches.get(0).jobId().toString()))
                .andExpect(jsonPath("$[0].companyName").value("Công ty ABC"))
                .andExpect(jsonPath("$[0].missingSkills[0]").value("Docker"))
                .andExpect(jsonPath("$[0].aiGenerated").value(true))
                .andExpect(jsonPath("$[0].explanation").value(
                        "[Mock] Vị trí này khá phù hợp với bạn (khớp 95%). Điểm mạnh: Java. Cần bổ sung: Docker."))
                .andExpect(jsonPath("$[3].explanation").value(
                        "[Mock] Vị trí này phù hợp một phần với bạn (khớp 65%). Điểm mạnh: Java. Cần bổ sung: Docker."))
                .andExpect(jsonPath("$[4].aiGenerated").value(true))
                .andExpect(jsonPath("$[5].aiGenerated").value(false))
                .andExpect(jsonPath("$[5].explanation").value(
                        "Bạn đạt 1/2 kỹ năng JD yêu cầu (Java). Còn thiếu hoặc chưa đủ mức: Docker."));

        verify(aiClient, times(5)).complete(anyString(), any());
        assertThat(repository.count()).isEqualTo(6);
    }

    @Test
    void secondCallWithin24hDoesNotCallAiAgain() throws Exception {
        call("").andExpect(status().isOk());
        call("").andExpect(status().isOk()).andExpect(jsonPath("$[0].aiGenerated").value(true));

        verify(aiClient, times(5)).complete(anyString(), any());
    }

    @Test
    void changedProfileOrJobRecomputesOnlyThatJob() throws Exception {
        call("").andExpect(status().isOk());
        JobMatch first = matches.get(0);
        matches.set(0, new JobMatch(first.jobId(), first.title(), first.city(), first.workMode(), first.deadline(),
                first.company(), 99, false, first.met(), first.missing(), "fp-changed"));

        call("").andExpect(status().isOk()).andExpect(jsonPath("$[0].score").value(99));

        verify(aiClient, times(6)).complete(anyString(), any());
    }

    @Test
    void refreshBypassesSavedExplanations() throws Exception {
        call("").andExpect(status().isOk());
        call("?refresh=true").andExpect(status().isOk());

        verify(aiClient, times(10)).complete(anyString(), any());
    }

    @Test
    void aiErrorStillReturnsListWithDefaultSentence() throws Exception {
        doThrow(new IllegalStateException("401 invalid api key")).when(aiClient).complete(anyString(), any());

        call("")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(6))
                .andExpect(jsonPath("$[0].aiGenerated").value(false))
                .andExpect(jsonPath("$[0].explanation").value(
                        "Bạn đạt 1/2 kỹ năng JD yêu cầu (Java). Còn thiếu hoặc chưa đủ mức: Docker."));
    }

    @Test
    void aiSlowerThanTimeoutFallsBack() throws Exception {
        doAnswer(inv -> {
            Thread.sleep(3000);
            return new AiReply("quá muộn", null, null);
        }).when(aiClient).complete(anyString(), any());
        long start = System.currentTimeMillis();

        call("").andExpect(status().isOk()).andExpect(jsonPath("$[0].aiGenerated").value(false));

        // 5 lời gọi chạy song song, mỗi lời gọi chờ tối đa 1 giây (timeout trong test).
        assertThat(System.currentTimeMillis() - start).isLessThan(2500);
    }

    @Test
    void promptHasOnlySkillDataNoPersonalInfo() throws Exception {
        call("").andExpect(status().isOk());

        ArgumentCaptor<String> prompts = ArgumentCaptor.forClass(String.class);
        verify(aiClient, atLeastOnce()).complete(prompts.capture(), any());
        Pattern email = Pattern.compile("[\\w.+-]+@[\\w-]+\\.[\\w.]+");
        Pattern phone = Pattern.compile("(\\+84|0)\\d{9}");
        for (String p : prompts.getAllValues()) {
            assertThat(p).contains("Java 82/70 (bắt buộc)").contains("Docker 0/50");
            assertThat(email.matcher(p).find()).isFalse();
            assertThat(phone.matcher(p).find()).isFalse();
            assertThat(p).doesNotContain(CANDIDATE.toString()).doesNotContain("Công ty ABC")
                    .doesNotContain("Java Developer");
        }
    }

    @Test
    void emptyMatchListSkipsAi() throws Exception {
        matches.clear();

        call("").andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));

        verify(aiClient, never()).complete(anyString(), any());
    }

    @Test
    void limitAndRoleAreChecked() throws Exception {
        call("?limit=0").andExpect(status().isBadRequest());
        call("?limit=21").andExpect(status().isBadRequest());
        mvc.perform(get("/me/job-recommendations")
                        .header("Authorization", "Bearer " + jwt.generateJwtToken(UUID.randomUUID(), Role.HR, null)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/me/job-recommendations")).andExpect(status().isUnauthorized());
    }
}
