package com.rikkei.jobs.assessment.nt08;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.assessment.client.ChangeLogClient;
import com.rikkei.jobs.assessment.repository.EvaluationRepository;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.common.nt08.Nt08Security;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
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
 * NT-08 · assessment-service (phiếu đánh giá mentor, mẫu phiếu).
 * Kiểm quyền 403, phiếu của mentor khác 404, token xấu 401, XSS ở nhận xét, ràng buộc DB.
 */
@Tag(Nt08Security.TAG)
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:nt08_assessment;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=validate",
    "app.jwt.secret=" + Nt08Security.TEST_SECRET
})
@AutoConfigureMockMvc
class Nt08AssessmentSecurityTest {
    @org.springframework.boot.test.mock.mockito.MockBean
    com.rikkei.jobs.assessment.service.InternshipEvaluationAccess internshipAccess;

    static final String TEMPLATE = "a1000000-0000-0000-0000-000000000001";
    static final String CRITERION_JAVA = "b1000000-0000-0000-0000-000000000001";
    static final String CRITERION_SPRING = "b1000000-0000-0000-0000-000000000002";

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired EvaluationRepository evaluations;
    @MockBean ChangeLogClient changeLog;

    @AfterEach
    void cleanUp() {
        evaluations.deleteAll();
    }

    String bearer(UUID id, Role role) {
        return "Bearer " + jwt.generateJwtToken(id, role, null);
    }

    String evaluationBody(String comment) throws Exception {
        return """
            {"templateId":"%s","userId":"%s","context":"INTERNSHIP","batchId":"%s","overallComment":%s,
             "scores":[{"criterionId":"%s","score":90,"comment":%s},{"criterionId":"%s","score":80,"comment":"Ổn"}]}
            """.formatted(TEMPLATE, UUID.randomUUID(), UUID.randomUUID(), json.writeValueAsString(comment),
            CRITERION_JAVA, json.writeValueAsString(comment), CRITERION_SPRING);
    }

    String create(UUID mentor, String comment) throws Exception {
        String response = mvc.perform(post("/evaluations").header("Authorization", bearer(mentor, Role.MENTOR))
                .contentType(MediaType.APPLICATION_JSON).content(evaluationBody(comment)))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(response).path("id").asText();
    }

    // ---------- Sai vai trò → 403 ----------

    static Stream<Arguments> wrongRole() {
        return Stream.of(
            Arguments.of(Role.CANDIDATE, "/evaluation-templates"),
            Arguments.of(Role.HR, "/evaluation-templates"),
            Arguments.of(Role.MENTOR, "/admin/evaluation-templates"),
            Arguments.of(Role.STAFF, "/admin/evaluation-templates"),
            Arguments.of(Role.MENTOR, "/profiles/" + UUID.randomUUID() + "/evaluations"));
    }

    @ParameterizedTest(name = "{0} GET {1} → 403")
    @MethodSource("wrongRole")
    void wrongRoleIsForbidden(Role role, String url) throws Exception {
        mvc.perform(get(url).header("Authorization", bearer(UUID.randomUUID(), role)))
            .andExpect(status().isForbidden());
    }

    @Test
    void hrCannotWriteEvaluations() throws Exception {
        mvc.perform(post("/evaluations").header("Authorization", bearer(UUID.randomUUID(), Role.HR))
                .contentType(MediaType.APPLICATION_JSON).content(evaluationBody("HR giả mentor")))
            .andExpect(status().isForbidden());
    }

    // ---------- Phiếu của mentor khác → 404 ----------

    @Test
    void mentorCannotReadOrEditAnotherMentorsEvaluation() throws Exception {
        UUID mentorA = UUID.randomUUID();
        String id = create(mentorA, "Phiếu của mentor A");
        String mentorB = bearer(UUID.randomUUID(), Role.MENTOR);
        mvc.perform(get("/evaluations/" + id).header("Authorization", mentorB)).andExpect(status().isNotFound());
        mvc.perform(put("/evaluations/" + id).header("Authorization", mentorB)
                .contentType(MediaType.APPLICATION_JSON).content(evaluationBody("Sửa trộm")))
            .andExpect(status().isNotFound());
        mvc.perform(post("/evaluations/" + id + "/submit").header("Authorization", mentorB))
            .andExpect(status().isNotFound());
        // Đối chứng: chính mentor A vẫn đọc được.
        mvc.perform(get("/evaluations/" + id).header("Authorization", bearer(mentorA, Role.MENTOR)))
            .andExpect(status().isOk());
    }

    // ---------- Token xấu → 401 ----------

    static Stream<Arguments> badTokens() {
        return Nt08Security.badTokens(Nt08Security.TEST_SECRET, UUID.randomUUID(), Role.MENTOR, null)
            .entrySet().stream().map(e -> Arguments.of(e.getKey(), e.getValue()));
    }

    @ParameterizedTest(name = "token {0} → 401")
    @MethodSource("badTokens")
    void badTokenIsUnauthorized(String kind, String token) throws Exception {
        mvc.perform(get("/evaluation-templates").header("Authorization", "Bearer " + token))
            .andExpect(status().isUnauthorized());
    }

    // ---------- XSS ở nhận xét của mentor ----------

    @Test
    void xssInMentorCommentsIsStoredAsPlainText() throws Exception {
        UUID mentor = UUID.randomUUID();
        String id = create(mentor, Nt08Security.XSS);
        mvc.perform(get("/evaluations/" + id).header("Authorization", bearer(mentor, Role.MENTOR)))
            .andExpect(status().isOk())
            .andExpect(header().string("X-Content-Type-Options", "nosniff"))
            .andExpect(jsonPath("$.overallComment").value(Nt08Security.XSS))
            .andExpect(jsonPath("$.scores[?(@.criterionId=='" + CRITERION_JAVA + "')].comment")
                .value(org.hamcrest.Matchers.hasItem(Nt08Security.XSS)));
    }

    // ---------- Ràng buộc DB ----------

    @Test
    void databaseRejectsInvalidRows() throws Exception {
        String id = create(UUID.randomUUID(), "Phiếu mẫu");
        assertThatThrownBy(() -> jdbc.update("insert into assessment.evaluations(id, template_id, user_id, mentor_id, context, "
            + "created_at, updated_at) values (?, ?, ?, ?, 'INTERNSHIP', current_timestamp, current_timestamp)",
            UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()))
            .as("khoá ngoại evaluations.template_id").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("update assessment.evaluation_scores set score = 101 where evaluation_id = ?",
            UUID.fromString(id)))
            .as("check điểm 0–100").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("insert into assessment.evaluation_scores(evaluation_id, criterion_id, score) "
            + "values (?, ?, 50)", UUID.fromString(id), UUID.fromString(CRITERION_JAVA)))
            .as("khoá chính một tiêu chí một điểm").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("update assessment.evaluations set status = 'DONE' where id = ?", UUID.fromString(id)))
            .as("check trạng thái").isInstanceOf(DataIntegrityViolationException.class);
    }
}
