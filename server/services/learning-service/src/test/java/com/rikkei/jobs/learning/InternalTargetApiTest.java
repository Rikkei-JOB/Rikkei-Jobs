package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.common.nt08.Nt08Security;
import com.rikkei.jobs.learning.client.JobSkillClient;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * DG-03 · API nội bộ {@code GET /internal/users/{userId}/target-skills} của learning-service.
 * Kiểm: khoá X-Internal-Key là lớp bảo vệ duy nhất (JWT không thay được khoá), dữ liệu mục tiêu trả đúng,
 * mục tiêu JD không gọi company-service, và các API khác vẫn cần JWT còn phần /internal/** còn lại vẫn chặn.
 */
@SpringBootTest(properties = {
    "app.jwt.secret=" + Nt08Security.TEST_SECRET,
    "app.internal.service-key=test-internal-key"})
@ActiveProfiles("h2")
@AutoConfigureMockMvc
class InternalTargetApiTest {

    static final UUID POS_JAVA_BACKEND = UUID.fromString("00000000-0000-0000-0004-000000000001");
    /** Java Backend Fresher có 8 kỹ năng yêu cầu (seed V2__seed_positions.sql). */
    static final int POS_JAVA_BACKEND_SKILLS = 8;
    static final String KEY = "test-internal-key";
    static final String HEADER = "X-Internal-Key";

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper objectMapper;
    @MockBean JobSkillClient jobSkillClient;

    String bearer(UUID id, Role role) {
        return "Bearer " + jwt.generateJwtToken(id, role, null);
    }

    String url(UUID userId) {
        return "/internal/users/" + userId + "/target-skills";
    }

    @Test
    void rejectsMissingKey() throws Exception {
        mvc.perform(get(url(UUID.randomUUID())))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void rejectsWrongKey() throws Exception {
        mvc.perform(get(url(UUID.randomUUID())).header(HEADER, "sai-khoa"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void rejectsJwtWithoutKey() throws Exception {
        // Token ADMIN hợp lệ nhưng không có khoá nội bộ: JWT không thay được khoá.
        mvc.perform(get(url(UUID.randomUUID())).header("Authorization", bearer(UUID.randomUUID(), Role.ADMIN)))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void returnsPositionSkills() throws Exception {
        UUID candidate = UUID.randomUUID();
        mvc.perform(put("/me/target").header("Authorization", bearer(candidate, Role.CANDIDATE))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"positionId\":\"" + POS_JAVA_BACKEND + "\"}"))
            .andExpect(status().isOk());

        MvcResult result = mvc.perform(get(url(candidate)).header(HEADER, KEY))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.targetType").value("POSITION"))
            .andExpect(jsonPath("$.targetName").value(not(nullValue())))
            .andExpect(jsonPath("$.targetName").isNotEmpty())
            .andExpect(jsonPath("$.skillIds", hasSize(POS_JAVA_BACKEND_SKILLS)))
            .andReturn();

        JsonNode skillIds = objectMapper.readTree(result.getResponse().getContentAsString()).get("skillIds");
        for (JsonNode id : skillIds) {
            // Mỗi phần tử phải là UUID hợp lệ; UUID.fromString ném nếu không đúng dạng.
            assertThat(UUID.fromString(id.asText())).isNotNull();
        }
    }

    @Test
    void returnsNullTargetWhenNotChosen() throws Exception {
        mvc.perform(get(url(UUID.randomUUID())).header(HEADER, KEY))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.targetType").value(nullValue()))
            .andExpect(jsonPath("$.targetName").value(nullValue()))
            .andExpect(jsonPath("$.skillIds").isEmpty());
    }

    @Test
    void returnsJobWithoutCallingCompany() throws Exception {
        UUID candidate = UUID.randomUUID();
        // Mục tiêu là JD: position_id null, job_id có giá trị. Ghi thẳng để không gọi company-service khi đặt mục tiêu.
        jdbc.update("insert into learning.candidate_targets(user_id, job_id, chosen_at) "
            + "values (?, ?, current_timestamp)", candidate, UUID.randomUUID());

        mvc.perform(get(url(candidate)).header(HEADER, KEY))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.targetType").value("JOB"))
            .andExpect(jsonPath("$.skillIds").isEmpty());

        // JD đổi theo từng tin nên không phân giải kỹ năng: không được gọi sang company-service.
        verifyNoInteractions(jobSkillClient);
    }

    @Test
    void otherEndpointsStillRequireJwt() throws Exception {
        // API người dùng vẫn cần JWT.
        mvc.perform(get("/me/target")).andExpect(status().isUnauthorized());
        // Sai method trên endpoint nội bộ: không bao giờ 200 (405 hoặc 401).
        mvc.perform(post(url(UUID.randomUUID())).header(HEADER, KEY))
            .andExpect(status().is(not(200)));
        // /internal/** còn lại không có controller và không có khoá: vẫn authenticated() → 401, không rò rỉ 404.
        mvc.perform(get("/internal/khac")).andExpect(status().isUnauthorized());
    }
}

/**
 * Bối cảnh riêng: khoá dịch vụ nội bộ cấu hình rỗng → từ chối mọi lời gọi, kể cả khi gửi khoá bất kỳ.
 */
@SpringBootTest(properties = {
    "app.jwt.secret=" + Nt08Security.TEST_SECRET,
    "app.internal.service-key="})
@ActiveProfiles("h2")
@AutoConfigureMockMvc
class InternalTargetKeyNotConfiguredTest {

    @Autowired MockMvc mvc;
    @MockBean JobSkillClient jobSkillClient;

    String url() {
        return "/internal/users/" + UUID.randomUUID() + "/target-skills";
    }

    @Test
    void rejectsEmptyKey() throws Exception {
        mvc.perform(get(url()).header("X-Internal-Key", ""))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void rejectsAnyKeyWhenNotConfigured() throws Exception {
        mvc.perform(get(url()).header("X-Internal-Key", "test-internal-key"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }
}
