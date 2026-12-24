package com.rikkei.jobs.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.ai.client.AiClient;
import com.rikkei.jobs.ai.client.AiOptions;
import com.rikkei.jobs.ai.client.CompanyMatchClient;
import com.rikkei.jobs.ai.client.CompanyMatchClient.Company;
import com.rikkei.jobs.ai.client.CompanyMatchClient.JobMatch;
import com.rikkei.jobs.ai.client.CompanyMatchClient.SkillMatch;
import com.rikkei.jobs.ai.config.AiProvider;
import com.rikkei.jobs.ai.entity.AiCallStatus;
import com.rikkei.jobs.ai.entity.AiLog;
import com.rikkei.jobs.ai.repository.AiConfigRepository;
import com.rikkei.jobs.ai.repository.AiLogRepository;
import com.rikkei.jobs.ai.repository.AiUsageRepository;
import com.rikkei.jobs.ai.repository.JobRecommendationRepository;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** AI-05: che dữ liệu, hạn mức, bật/tắt, nhật ký và quyền ADMIN. */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:aicontrol;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "app.jwt.secret=test_secret_test_secret_test_secret_test_secret",
    "app.ai.provider=mock",
    "app.ai.timeout-seconds=1"
})
@AutoConfigureMockMvc
class AiControlApiTest {

    private static final UUID ADMIN = UUID.randomUUID();
    private static final UUID CANDIDATE = UUID.randomUUID();

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired AiLogRepository logs;
    @Autowired AiUsageRepository usage;
    @Autowired AiConfigRepository config;
    @Autowired JobRecommendationRepository recommendations;
    @MockBean CompanyMatchClient companyMatches;
    @SpyBean AiClient aiClient;

    @BeforeEach
    void setUp() {
        logs.deleteAll();
        usage.deleteAll();
        config.deleteAll();
        recommendations.deleteAll();
        reset(aiClient);
        when(companyMatches.topMatches(anyInt(), anyString())).thenReturn(List.of(new JobMatch(UUID.randomUUID(),
                "Java Developer", "Hà Nội", "HYBRID", LocalDate.now().plusDays(30),
                new Company(UUID.randomUUID(), "Công ty ABC", null), 80, false,
                List.of(new SkillMatch("Java", true, 70, new BigDecimal("82"))),
                List.of(new SkillMatch("Docker", false, 50, null)), "fp")));
    }

    private String token(UUID user, Role role) {
        return "Bearer " + jwt.generateJwtToken(user, role, null);
    }

    private ResultActions testPrompt(String prompt) throws Exception {
        return mvc.perform(post("/admin/ai-config/test-prompt").header("Authorization", token(ADMIN, Role.ADMIN))
                .contentType(MediaType.APPLICATION_JSON).content("{\"prompt\":\"" + prompt + "\"}"));
    }

    private ResultActions saveConfig(int limit, boolean enabled) throws Exception {
        return mvc.perform(put("/admin/ai-config").header("Authorization", token(ADMIN, Role.ADMIN))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"provider\":\"MOCK\",\"model\":\"\",\"temperature\":0.3,\"maxTokens\":200,"
                        + "\"dailyLimitPerUser\":" + limit + ",\"enabled\":" + enabled + "}"));
    }

    private ResultActions recommend() throws Exception {
        return mvc.perform(get("/me/job-recommendations").header("Authorization", token(CANDIDATE, Role.CANDIDATE)));
    }

    @Test
    void personalDataIsMaskedBeforeModelAndInLog() throws Exception {
        testPrompt("Liên hệ a@b.com, 0912345678, CCCD 001203004567")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.maskedPrompt").value("Liên hệ [EMAIL], [PHONE], CCCD [ID]"))
                .andExpect(jsonPath("$.response").isNotEmpty());

        ArgumentCaptor<String> sent = ArgumentCaptor.forClass(String.class);
        verify(aiClient).complete(sent.capture(), any());
        assertThat(sent.getValue()).isEqualTo("Liên hệ [EMAIL], [PHONE], CCCD [ID]");

        AiLog entry = logs.findAll().getFirst();
        assertThat(entry.getPromptMasked()).isEqualTo("Liên hệ [EMAIL], [PHONE], CCCD [ID]")
                .doesNotContain("a@b.com").doesNotContain("0912345678");
        assertThat(entry.getStatus()).isEqualTo(AiCallStatus.OK);
        assertThat(entry.getUserId()).isEqualTo(ADMIN);
        assertThat(entry.getTokensIn()).isPositive();
        assertThat(entry.getLatencyMs()).isNotNull();
    }

    @Test
    void thirdCallOverLimitOfTwoIsBlockedAndLogged() throws Exception {
        saveConfig(2, true).andExpect(status().isOk()).andExpect(jsonPath("$.dailyLimitPerUser").value(2));

        testPrompt("lần 1").andExpect(status().isOk());
        testPrompt("lần 2").andExpect(status().isOk());
        testPrompt("lần 3")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));

        mvc.perform(get("/admin/ai-logs?status=BLOCKED").header("Authorization", token(ADMIN, Role.ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].promptMasked").value("lần 3"))
                .andExpect(jsonPath("$.items[0].errorMessage").value("Vượt hạn mức 2 lượt/ngày"));
        mvc.perform(get("/ai/status").header("Authorization", token(ADMIN, Role.ADMIN)))
                .andExpect(jsonPath("$.usedToday").value(2))
                .andExpect(jsonPath("$.remainingToday").value(0));
    }

    @Test
    void recommendationsOverLimitFallBackInsteadOfFailing() throws Exception {
        saveConfig(1, true).andExpect(status().isOk());
        when(companyMatches.topMatches(anyInt(), anyString())).thenReturn(List.of(job(90), job(80)));

        recommend()
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].aiGenerated").value(true))
                .andExpect(jsonPath("$[1].aiGenerated").value(false));

        assertThat(logs.findAll()).extracting(AiLog::getStatus)
                .containsExactlyInAnyOrder(AiCallStatus.OK, AiCallStatus.BLOCKED);
    }

    @Test
    void disabledAiSaysTemporarilyOffWithout500() throws Exception {
        saveConfig(50, false).andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(false));

        testPrompt("xin chào")
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("AI_DISABLED"))
                .andExpect(jsonPath("$.message").value("AI đang tạm tắt, vui lòng thử lại sau."));
        recommend()
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].aiGenerated").value(false));
        mvc.perform(get("/ai/status").header("Authorization", token(CANDIDATE, Role.CANDIDATE)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.message").value("AI đang tạm tắt, vui lòng thử lại sau."));

        verify(aiClient, org.mockito.Mockito.never()).complete(anyString(), any());
        assertThat(logs.findAll()).allMatch(l -> l.getStatus() == AiCallStatus.BLOCKED
                && "AI đang tắt".equals(l.getErrorMessage()));
    }

    @Test
    void configChangeAppliesToNextCallWithoutRestart() throws Exception {
        mvc.perform(get("/admin/ai-config").header("Authorization", token(ADMIN, Role.ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.provider").value("MOCK"))
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.providers.length()").value(4));

        saveConfig(7, true)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.model").value("mock"))
                .andExpect(jsonPath("$.updatedBy").value(ADMIN.toString()));
        testPrompt("hi").andExpect(status().isOk());

        ArgumentCaptor<AiOptions> options = ArgumentCaptor.forClass(AiOptions.class);
        verify(aiClient).complete(anyString(), options.capture());
        assertThat(options.getValue()).isEqualTo(new AiOptions(AiProvider.MOCK, "mock", 0.3, 200));
    }

    @Test
    void modelErrorIsLoggedAsError() throws Exception {
        doThrow(new IllegalStateException("401 invalid api key")).when(aiClient).complete(anyString(), any());

        testPrompt("hi")
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("AI_UNAVAILABLE"));

        AiLog entry = logs.findAll().getFirst();
        assertThat(entry.getStatus()).isEqualTo(AiCallStatus.ERROR);
        assertThat(entry.getErrorMessage()).contains("401 invalid api key");
    }

    @Test
    void logsFilterAndUsageSummary() throws Exception {
        testPrompt("một").andExpect(status().isOk());
        recommend().andExpect(status().isOk());
        String admin = token(ADMIN, Role.ADMIN);

        mvc.perform(get("/admin/ai-logs?feature=RECOMMEND").header("Authorization", admin))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].userId").value(CANDIDATE.toString()));
        mvc.perform(get("/admin/ai-logs?userId=" + ADMIN).header("Authorization", admin))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].feature").value("TEST"));
        mvc.perform(get("/admin/ai-logs?from=2000-01-01&to=2000-01-02").header("Authorization", admin))
                .andExpect(jsonPath("$.total").value(0));
        mvc.perform(get("/admin/ai-logs?size=101").header("Authorization", admin)).andExpect(status().isBadRequest());
        mvc.perform(get("/admin/ai-logs?feature=FOO").header("Authorization", admin)).andExpect(status().isBadRequest());

        mvc.perform(get("/admin/ai-usage/summary").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.byDay.length()").value(14))
                .andExpect(jsonPath("$.total.total").value(2))
                .andExpect(jsonPath("$.total.ok").value(2))
                .andExpect(jsonPath("$.byDay[13].total").value(2))
                .andExpect(jsonPath("$.byFeature.length()").value(2));
        mvc.perform(get("/admin/ai-usage/summary?from=2026-01-01&to=2026-12-31").header("Authorization", admin))
                .andExpect(status().isBadRequest());
    }

    @Test
    void invalidConfigIs400() throws Exception {
        mvc.perform(put("/admin/ai-config").header("Authorization", token(ADMIN, Role.ADMIN))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"provider\":\"MOCK\",\"temperature\":3,\"maxTokens\":0,\"dailyLimitPerUser\":0,"
                                + "\"enabled\":true}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.temperature").exists())
                .andExpect(jsonPath("$.errors.maxTokens").exists())
                .andExpect(jsonPath("$.errors.dailyLimitPerUser").exists());
    }

    @Test
    void nonAdminIs403() throws Exception {
        for (Role role : List.of(Role.CANDIDATE, Role.HR, Role.MENTOR, Role.STAFF)) {
            String t = token(UUID.randomUUID(), role);
            mvc.perform(get("/admin/ai-config").header("Authorization", t)).andExpect(status().isForbidden());
            mvc.perform(get("/admin/ai-logs").header("Authorization", t)).andExpect(status().isForbidden());
            mvc.perform(get("/admin/ai-usage/summary").header("Authorization", t)).andExpect(status().isForbidden());
            mvc.perform(put("/admin/ai-config").header("Authorization", t).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"provider\":\"MOCK\",\"temperature\":0.5,\"maxTokens\":100,"
                            + "\"dailyLimitPerUser\":5,\"enabled\":false}")).andExpect(status().isForbidden());
            mvc.perform(post("/admin/ai-config/test-prompt").header("Authorization", t)
                    .contentType(MediaType.APPLICATION_JSON).content("{\"prompt\":\"hi\"}"))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(get("/admin/ai-config")).andExpect(status().isUnauthorized());
    }

    private static JobMatch job(int score) {
        return new JobMatch(UUID.randomUUID(), "JD " + score, null, null, null, null, score, false,
                List.of(new SkillMatch("Java", true, 70, new BigDecimal("82"))), List.of(), "fp" + score);
    }
}
