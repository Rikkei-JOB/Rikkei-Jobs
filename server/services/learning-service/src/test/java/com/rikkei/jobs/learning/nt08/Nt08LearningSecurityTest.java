package com.rikkei.jobs.learning.nt08;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.common.nt08.Nt08Security;
import com.rikkei.jobs.learning.client.JobSkillClient;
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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * NT-08 · learning-service (mục tiêu nghề nghiệp, phân tích khoảng thiếu).
 * Kiểm quyền 403, dữ liệu của ứng viên khác không lộ, token xấu 401, ràng buộc DB.
 */
@Tag(Nt08Security.TAG)
@SpringBootTest(properties = "app.jwt.secret=" + Nt08Security.TEST_SECRET)
@ActiveProfiles("h2")
@AutoConfigureMockMvc
class Nt08LearningSecurityTest {

    static final UUID POS_JAVA_BACKEND = UUID.fromString("00000000-0000-0000-0004-000000000001");

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired JdbcTemplate jdbc;
    @MockBean JobSkillClient jobSkillClient;

    String bearer(UUID id, Role role) {
        return "Bearer " + jwt.generateJwtToken(id, role, null);
    }

    static Stream<Arguments> wrongRole() {
        return Stream.of(
            Arguments.of(Role.HR, "/me/target"),
            Arguments.of(Role.STAFF, "/me/gap-analysis"),
            Arguments.of(Role.MENTOR, "/target-positions"),
            Arguments.of(Role.ADMIN, "/me/target"));
    }

    @ParameterizedTest(name = "{0} GET {1} → 403")
    @MethodSource("wrongRole")
    void wrongRoleIsForbidden(Role role, String url) throws Exception {
        mvc.perform(get(url).header("Authorization", bearer(UUID.randomUUID(), role)))
            .andExpect(status().isForbidden());
    }

    @Test
    void hrCannotSetCandidateTarget() throws Exception {
        mvc.perform(put("/me/target").header("Authorization", bearer(UUID.randomUUID(), Role.HR))
                .contentType(MediaType.APPLICATION_JSON).content("{\"positionId\":\"" + POS_JAVA_BACKEND + "\"}"))
            .andExpect(status().isForbidden());
    }

    @Test
    void candidateSeesOnlyOwnTarget() throws Exception {
        UUID a = UUID.randomUUID();
        mvc.perform(put("/me/target").header("Authorization", bearer(a, Role.CANDIDATE))
                .contentType(MediaType.APPLICATION_JSON).content("{\"positionId\":\"" + POS_JAVA_BACKEND + "\"}"))
            .andExpect(status().isOk());
        // API chỉ có dạng /me nên không có id của người khác để đoán; ứng viên B không thấy mục tiêu của A.
        mvc.perform(get("/me/target").header("Authorization", bearer(UUID.randomUUID(), Role.CANDIDATE)))
            .andExpect(status().isNotFound());
        mvc.perform(get("/me/target").header("Authorization", bearer(a, Role.CANDIDATE)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(POS_JAVA_BACKEND.toString()));
    }

    static Stream<Arguments> badTokens() {
        return Nt08Security.badTokens(Nt08Security.TEST_SECRET, UUID.randomUUID(), Role.CANDIDATE, null)
            .entrySet().stream().map(e -> Arguments.of(e.getKey(), e.getValue()));
    }

    @ParameterizedTest(name = "token {0} → 401")
    @MethodSource("badTokens")
    void badTokenIsUnauthorized(String kind, String token) throws Exception {
        mvc.perform(get("/me/target").header("Authorization", "Bearer " + token)).andExpect(status().isUnauthorized());
    }

    @Test
    void databaseRejectsInvalidRows() {
        assertThatThrownBy(() -> jdbc.update("insert into learning.candidate_targets(user_id, position_id, job_id, "
            + "chosen_at) values (?, null, null, current_timestamp)", UUID.randomUUID()))
            .as("check đúng một mục tiêu").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("insert into learning.candidate_targets(user_id, position_id, "
            + "chosen_at) values (?, ?, current_timestamp)", UUID.randomUUID(), UUID.randomUUID()))
            .as("khoá ngoại vị trí").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("insert into learning.target_positions(id, code, name) "
            + "select ?, code, name from learning.target_positions limit 1", UUID.randomUUID()))
            .as("unique mã vị trí").isInstanceOf(DataIntegrityViolationException.class);
    }
}
