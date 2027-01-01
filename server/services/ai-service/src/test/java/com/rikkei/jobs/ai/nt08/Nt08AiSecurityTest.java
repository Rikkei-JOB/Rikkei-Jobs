package com.rikkei.jobs.ai.nt08;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.ai.client.CompanyMatchClient;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.common.nt08.Nt08Security;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * NT-08 · ai-service (gợi ý việc làm, cấu hình và nhật ký AI).
 * Kiểm quyền 403 (khu quản trị AI chỉ ADMIN, gợi ý việc chỉ ứng viên), token xấu 401, ràng buộc DB.
 */
@Tag(Nt08Security.TAG)
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:nt08_ai;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "app.jwt.secret=" + Nt08Security.TEST_SECRET,
    "app.ai.provider=mock",
    "app.ai.timeout-seconds=1"
})
@AutoConfigureMockMvc
class Nt08AiSecurityTest {

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired JdbcTemplate jdbc;
    @MockBean CompanyMatchClient companyMatches;

    String bearer(Role role) {
        return "Bearer " + jwt.generateJwtToken(UUID.randomUUID(), role, null);
    }

    static Stream<Arguments> wrongRole() {
        return Stream.of(
            Arguments.of(Role.CANDIDATE, "/admin/ai-config"),
            Arguments.of(Role.HR, "/admin/ai-logs"),
            Arguments.of(Role.STAFF, "/admin/ai-usage/summary"),
            Arguments.of(Role.MENTOR, "/admin/ai-config"),
            Arguments.of(Role.HR, "/me/job-recommendations"));
    }

    @ParameterizedTest(name = "{0} GET {1} → 403")
    @MethodSource("wrongRole")
    void wrongRoleIsForbidden(Role role, String url) throws Exception {
        mvc.perform(get(url).header("Authorization", bearer(role))).andExpect(status().isForbidden());
    }

    @Test
    void onlyAdminChangesAiConfig() throws Exception {
        String body = "{\"providerName\":\"Mock\",\"model\":\"mock\",\"temperature\":0.2,\"maxTokens\":512,"
            + "\"dailyLimitPerUser\":20,\"enabled\":false}";
        mvc.perform(put("/admin/ai-config").header("Authorization", bearer(Role.STAFF))
            .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        mvc.perform(post("/admin/ai-config/test-prompt").header("Authorization", bearer(Role.CANDIDATE))
            .contentType(MediaType.APPLICATION_JSON).content("{\"prompt\":\"hi\"}")).andExpect(status().isForbidden());
    }

    static Stream<Arguments> badTokens() {
        return Nt08Security.badTokens(Nt08Security.TEST_SECRET, UUID.randomUUID(), Role.ADMIN, null)
            .entrySet().stream().map(e -> Arguments.of(e.getKey(), e.getValue()));
    }

    @ParameterizedTest(name = "token {0} → 401")
    @MethodSource("badTokens")
    void badTokenIsUnauthorized(String kind, String token) throws Exception {
        mvc.perform(get("/admin/ai-config").header("Authorization", "Bearer " + token))
            .andExpect(status().isUnauthorized());
        mvc.perform(get("/ai/status").header("Authorization", "Bearer " + token)).andExpect(status().isUnauthorized());
    }

    @Test
    void databaseRejectsInvalidRows() {
        String insert = "insert into ai.ai_config(id, provider, provider_name, model, temperature, max_tokens, daily_limit_per_user, "
            + "enabled, updated_at) values (?, ?, 'n', 'm', ?, 100, 10, true, current_timestamp)";
        assertThatThrownBy(() -> jdbc.update(insert, 2, "MOCK", 0.5))
            .as("check một dòng cấu hình").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, 1, "HACKER", 0.5))
            .as("check provider").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, 1, "MOCK", 5))
            .as("check temperature").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("insert into ai.job_recommendations(user_id, job_id, score, explanation, "
            + "ai_generated, fingerprint, created_at) values (?, ?, 150, 'x', false, 'f', current_timestamp)",
            UUID.randomUUID(), UUID.randomUUID()))
            .as("check điểm gợi ý").isInstanceOf(DataIntegrityViolationException.class);
    }
}
