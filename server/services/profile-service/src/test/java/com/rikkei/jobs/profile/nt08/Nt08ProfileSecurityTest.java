package com.rikkei.jobs.profile.nt08;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.common.nt08.Nt08Security;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * NT-08 · profile-service (hồ sơ, CV, tệp, kỹ năng, duyệt hồ sơ, đồng bộ, quản trị).
 * Kiểm quyền 403/404, token xấu 401, HR xem hồ sơ không lộ liên hệ, upload, XSS, SQL injection, ràng buộc DB.
 */
@Tag(Nt08Security.TAG)
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:nt08_profile;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "app.jwt.secret=" + Nt08Security.TEST_SECRET,
    "app.sync.nightly-cron=-",
    "app.sync.on-open-enabled=false",
    "logging.level.root=WARN"
})
@AutoConfigureMockMvc
class Nt08ProfileSecurityTest {

    static final String CANARY_EMAIL = "candidate-canary@example.test";
    static final String CANARY_PHONE = "0901234567";
    static final byte[] PNG = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0};

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;

    UUID candidateA;
    UUID candidateB;

    @BeforeEach
    void seed() {
        // Bảng users của identity (dùng chung DB khi chạy thật); H2 của test không có nên tạo bản tối thiểu.
        jdbc.execute("CREATE TABLE IF NOT EXISTS public.users (id UUID PRIMARY KEY, email VARCHAR(255) NOT NULL, "
            + "full_name VARCHAR(255) NOT NULL, role VARCHAR(20) NOT NULL, lms_user_id VARCHAR(100) UNIQUE, "
            + "status VARCHAR(10) NOT NULL DEFAULT 'ACTIVE')");
        candidateA = UUID.randomUUID();
        candidateB = UUID.randomUUID();
        for (UUID id : new UUID[] {candidateA, candidateB}) {
            jdbc.update("insert into profile.candidate_profiles(user_id,full_name,email,phone,program,class_code,"
                + "course_name,visibility,consent_at,updated_at) values (?,?,?,?,?,?,?,?,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)",
                id, "Ứng viên NT08", CANARY_EMAIL, CANARY_PHONE, "IOC", "K62", "Java", "PUBLIC");
        }
    }

    String bearer(UUID user, Role role) {
        return "Bearer " + jwt.generateJwtToken(user, role, null);
    }

    ResultActions getAs(String url, String authorization) throws Exception {
        return mvc.perform(get(url).header("Authorization", authorization));
    }

    String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    // ---------- Sai vai trò → 403 ----------

    static Stream<Arguments> wrongRole() {
        return Stream.of(
            Arguments.of(Role.HR, "/profiles/me"),
            Arguments.of(Role.MENTOR, "/profile/cvs"),
            Arguments.of(Role.HR, "/profile/uploaded-cvs"),
            Arguments.of(Role.CANDIDATE, "/staff/profile-reviews"),
            Arguments.of(Role.CANDIDATE, "/staff/sync-runs"),
            Arguments.of(Role.STAFF, "/admin/skills"),
            Arguments.of(Role.HR, "/me/data-reports"),
            Arguments.of(Role.CANDIDATE, "/profiles/work/me"));
    }

    @ParameterizedTest(name = "{0} GET {1} → 403")
    @MethodSource("wrongRole")
    void wrongRoleIsForbidden(Role role, String url) throws Exception {
        getAs(url, bearer(UUID.randomUUID(), role)).andExpect(status().isForbidden());
    }

    // ---------- Dữ liệu người khác → 404 ----------

    @Test
    void candidateCannotTouchAnotherCandidatesRecordsAndFiles() throws Exception {
        String education = "{\"school\":\"Rikkei\",\"fromDate\":\"2022-09-01\"}";
        String educationId = json.readTree(body(mvc.perform(post("/profiles/me/educations")
                .header("Authorization", bearer(candidateB, Role.CANDIDATE))
                .contentType(MediaType.APPLICATION_JSON).content(education)).andExpect(status().isCreated())))
            .path("id").asText();
        String fileUrl = json.readTree(body(mvc.perform(multipart("/files")
                .file(new MockMultipartFile("file", "a.png", "image/png", PNG))
                .header("Authorization", bearer(candidateB, Role.CANDIDATE))).andExpect(status().is2xxSuccessful())))
            .path("url").asText();
        String fileId = fileUrl.substring(fileUrl.lastIndexOf('/') + 1);

        String a = bearer(candidateA, Role.CANDIDATE);
        mvc.perform(put("/profiles/me/educations/" + educationId).header("Authorization", a)
            .contentType(MediaType.APPLICATION_JSON).content(education)).andExpect(status().isNotFound());
        mvc.perform(delete("/profiles/me/educations/" + educationId).header("Authorization", a))
            .andExpect(status().isNotFound());
        getAs("/files/" + fileId, a).andExpect(status().isNotFound());
        getAs("/profile/cvs/" + UUID.randomUUID(), a).andExpect(status().isNotFound());
        // Đối chứng: chủ tệp vẫn tải được.
        getAs("/files/" + fileId, bearer(candidateB, Role.CANDIDATE)).andExpect(status().isOk());
    }

    // ---------- Token xấu → 401 ----------

    static Stream<Arguments> badTokens() {
        return Nt08Security.badTokens(Nt08Security.TEST_SECRET, UUID.randomUUID(), Role.CANDIDATE, null)
            .entrySet().stream().map(e -> Arguments.of(e.getKey(), e.getValue()));
    }

    @ParameterizedTest(name = "token {0} → 401")
    @MethodSource("badTokens")
    void badTokenIsUnauthorized(String kind, String token) throws Exception {
        getAs("/profiles/me", "Bearer " + token).andExpect(status().isUnauthorized());
    }

    // ---------- HR xem hồ sơ ứng viên: không có email/phone ----------

    @Test
    void hrViewOfCandidateNeverExposesContact() throws Exception {
        String hr = bearer(UUID.randomUUID(), Role.HR);
        for (String url : new String[] {"/profiles/" + candidateA + "/skills", "/profiles/" + candidateA + "/portfolio"}) {
            String response = body(getAs(url, hr).andExpect(status().isOk()));
            Nt08Security.assertNoContact(response);
        }
        // Đối chứng: chính ứng viên thấy liên hệ của mình, nên dữ liệu mồi có thật trong DB.
        getAs("/profiles/me", bearer(candidateA, Role.CANDIDATE))
            .andExpect(status().isOk()).andExpect(jsonPath("$.email").value(CANARY_EMAIL));
    }

    // ---------- Upload: sai loại, quá 5MB ----------

    @Test
    void uploadsRejectWrongTypeAndOversize() throws Exception {
        String a = bearer(candidateA, Role.CANDIDATE);
        byte[] exe = "MZ fake executable".getBytes(StandardCharsets.ISO_8859_1);
        mvc.perform(multipart("/files").file(new MockMultipartFile("file", "virus.pdf", "application/pdf", exe))
            .header("Authorization", a)).andExpect(status().isBadRequest());
        mvc.perform(multipart("/profile/uploaded-cvs").file(new MockMultipartFile("file", "cv.pdf",
            "application/pdf", PNG)).header("Authorization", a)).andExpect(status().isBadRequest());
        byte[] big = new byte[5 * 1024 * 1024 + 1];
        System.arraycopy(PNG, 0, big, 0, PNG.length);
        mvc.perform(multipart("/files").file(new MockMultipartFile("file", "big.png", "image/png", big))
            .header("Authorization", a))
            .andExpect(status().isPayloadTooLarge()).andExpect(jsonPath("$.code").value("FILE_TOO_LARGE"));
    }

    // ---------- XSS: lưu nguyên văn, trả JSON với nosniff ----------

    @Test
    void xssInFreeTextIsStoredAsPlainText() throws Exception {
        String a = bearer(candidateA, Role.CANDIDATE);
        String body = "{\"school\":\"Rikkei\",\"fromDate\":\"2022-09-01\",\"note\":" + json.writeValueAsString(Nt08Security.XSS) + "}";
        mvc.perform(post("/profiles/me/educations").header("Authorization", a)
            .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated());
        getAs("/profiles/me/educations", a).andExpect(status().isOk())
            .andExpect(header().string("X-Content-Type-Options", "nosniff"))
            .andExpect(jsonPath("$[0].note").value(Nt08Security.XSS));
    }

    // ---------- SQL injection ở ô tìm của cán bộ ----------

    @Test
    void sqlInjectionInStaffSearchIsHarmless() throws Exception {
        String staff = bearer(UUID.randomUUID(), Role.STAFF);
        int profiles = jdbc.queryForObject("select count(*) from profile.candidate_profiles", Integer.class);
        for (String payload : Nt08Security.SQL_INJECTION) {
            mvc.perform(get("/staff/profile-reviews").param("q", payload).header("Authorization", staff))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
            mvc.perform(get("/staff/sync/candidates").param("q", payload).header("Authorization", staff))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        }
        org.assertj.core.api.Assertions.assertThat(
            jdbc.queryForObject("select count(*) from profile.candidate_profiles", Integer.class)).isEqualTo(profiles);
    }

    // ---------- Ràng buộc DB ----------

    @Test
    void databaseRejectsInvalidRows() {
        assertThatThrownBy(() -> jdbc.update("insert into profile.skills(id, code, name, skill_group) "
            + "select ?, code, name, skill_group from profile.skills limit 1", UUID.randomUUID()))
            .as("unique skills.code").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("insert into profile.skill_scores(user_id, skill_id, verified_score, updated_at) "
            + "values (?, ?, 50, CURRENT_TIMESTAMP)", candidateA, UUID.randomUUID()))
            .as("khoá ngoại skill_scores.skill_id").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("insert into profile.educations(id, user_id, school, from_date) "
            + "values (?, ?, null, DATE '2022-01-01')", UUID.randomUUID(), candidateA))
            .as("not null educations.school").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("insert into profile.educations(id, user_id, school, from_date, gpa) "
            + "values (?, ?, 'Rikkei', DATE '2022-01-01', 11)", UUID.randomUUID(), candidateA))
            .as("check educations.gpa").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("update profile.score_weights set weight = 150 where source = 'LMS'"))
            .as("check score_weights.weight").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("insert into profile.candidate_profiles(user_id,full_name,email,program,"
            + "class_code,course_name,visibility,updated_at) values (?,?,?,?,?,?,?,CURRENT_TIMESTAMP)",
            candidateA, "Trùng", "x@test", "IOC", "K62", "Java", "PUBLIC"))
            .as("khoá chính candidate_profiles").isInstanceOf(DataIntegrityViolationException.class);
    }
}
