package com.rikkei.jobs.profile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.profile.client.LearningTargetClient;
import com.rikkei.jobs.profile.client.LearningTargetClient.LearningTarget;
import com.rikkei.jobs.profile.dto.VerifiedSkillRecord;
import com.rikkei.jobs.profile.entity.MappingSource;
import com.rikkei.jobs.profile.service.SkillProfileService;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Kiểm thử API chỉ số năng lực chung DG-03 M4 trên H2: công thức trung bình, điểm chỉnh tay, lý do null, lỗi dịch vụ và quyền xem. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:dg03_composite_api;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "app.jwt.secret=test_secret_test_secret_test_secret_test_secret",
        "app.sync.nightly-cron=-",
        "app.sync.on-open-enabled=false",
        "spring.jpa.show-sql=false",
        "logging.level.root=WARN"
})
@AutoConfigureMockMvc
class CompositeApiTest {
    private static final UUID ADMIN = UUID.fromString("14000000-0000-0000-0000-000000000009");
    private static final Instant RECORDED_AT = Instant.parse("2026-10-20T08:00:00Z");
    private static final String TARGET_NAME = "Java Backend";

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired SkillProfileService skillProfile;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;

    @MockBean LearningTargetClient learningTargetClient;

    private UUID javaId;
    private UUID sqlId;
    private UUID gitId;

    @BeforeEach
    void setUp() {
        cleanTables();
        jdbc.execute("CREATE TABLE IF NOT EXISTS public.users (id UUID PRIMARY KEY, email VARCHAR(255) NOT NULL, "
                + "full_name VARCHAR(255) NOT NULL, role VARCHAR(20) NOT NULL, lms_user_id VARCHAR(100) UNIQUE, "
                + "status VARCHAR(10) NOT NULL DEFAULT 'ACTIVE')");
        jdbc.update("DELETE FROM public.users");
        javaId = jdbc.queryForObject("SELECT id FROM profile.skills WHERE code = 'JAVA'", UUID.class);
        sqlId = jdbc.queryForObject("SELECT id FROM profile.skills WHERE code = 'SQL'", UUID.class);
        gitId = jdbc.queryForObject("SELECT id FROM profile.skills WHERE code = 'GIT'", UUID.class);
    }

    @AfterEach
    void tearDown() {
        cleanTables();
    }

    private void cleanTables() {
        for (String table : List.of("user_badges", "internships", "change_logs", "data_reports",
                "score_adjustments", "manual_overrides", "skill_evidences", "skill_scores",
                "external_records", "skill_profile_states", "candidate_profiles")) {
            jdbc.update("DELETE FROM profile." + table);
        }
        jdbc.update("UPDATE profile.skills SET active = TRUE");
        // Khôi phục trọng số mặc định DG-03 (V23): LMS 30, EXAM 20, INTERNSHIP 25, MENTOR 25.
        jdbc.update("UPDATE profile.score_weights SET weight = CASE source WHEN 'LMS' THEN 30 WHEN 'EXAM' THEN 20 "
                + "WHEN 'INTERNSHIP' THEN 25 ELSE 25 END");
    }

    @Test
    void ownComposite_whenPositionHasMissingSkill_returnsAverageWithZeroForMissingSkill() throws Exception {
        UUID owner = seedCandidateWithJava80AndSql60(false);
        stubDefaultJavaBackendTarget(owner);

        JsonNode composite = body(call(get("/profiles/me/composite"), Role.CANDIDATE, owner, null)
                .andExpect(status().isOk()));

        assertCompositeScore(composite, "46.666667", "FAIR", TARGET_NAME);

        JsonNode viaUserRoute = body(call(get("/profiles/" + owner + "/composite"), Role.CANDIDATE, owner, null)
                .andExpect(status().isOk()));
        assertThat(viaUserRoute).isEqualTo(composite);
    }

    @Test
    void ownComposite_whenAdminAdjustsAndDeletesSkillScore_updatesAndRestoresCompositeScore() throws Exception {
        UUID owner = seedCandidateWithJava80AndSql60(false);
        stubDefaultJavaBackendTarget(owner);
        String adjustPath = "/admin/users/" + owner + "/skills/" + javaId + "/score";

        call(put(adjustPath), Role.ADMIN, ADMIN, Map.of("score", 100, "reason", "thử"))
                .andExpect(status().isOk());

        JsonNode afterAdjust = body(call(get("/profiles/me/composite"), Role.CANDIDATE, owner, null)
                .andExpect(status().isOk()));
        assertCompositeScore(afterAdjust, "53.333333", "FAIR", TARGET_NAME);

        call(delete(adjustPath), Role.ADMIN, ADMIN, null)
                .andExpect(status().isOk());

        JsonNode afterDelete = body(call(get("/profiles/me/composite"), Role.CANDIDATE, owner, null)
                .andExpect(status().isOk()));
        assertCompositeScore(afterDelete, "46.666667", "FAIR", TARGET_NAME);
    }

    @Test
    void ownComposite_whenNoTargetChosen_returnsNullScoreWithNoTargetReason() throws Exception {
        UUID owner = seedCandidateWithJava80AndSql60(false);
        when(learningTargetClient.find(owner))
                .thenReturn(Optional.of(new LearningTarget(null, null, List.of())));

        JsonNode composite = body(call(get("/profiles/me/composite"), Role.CANDIDATE, owner, null)
                .andExpect(status().isOk()));

        assertNullComposite(composite, null, "NO_TARGET", false);
    }

    @Test
    void ownComposite_whenTargetIsJob_returnsNullScoreWithJobTargetReason() throws Exception {
        UUID owner = seedCandidateWithJava80AndSql60(false);
        when(learningTargetClient.find(owner))
                .thenReturn(Optional.of(new LearningTarget("JOB", null, List.of())));

        JsonNode composite = body(call(get("/profiles/me/composite"), Role.CANDIDATE, owner, null)
                .andExpect(status().isOk()));

        assertNullComposite(composite, null, "JOB_TARGET", false);
    }

    @Test
    void ownComposite_whenPositionHasNoSkills_returnsNullScoreWithNoSkillsReasonAndKeepsTargetName() throws Exception {
        UUID owner = seedCandidateWithJava80AndSql60(false);
        when(learningTargetClient.find(owner))
                .thenReturn(Optional.of(new LearningTarget("POSITION", TARGET_NAME, List.of())));

        JsonNode composite = body(call(get("/profiles/me/composite"), Role.CANDIDATE, owner, null)
                .andExpect(status().isOk()));

        assertNullComposite(composite, TARGET_NAME, "NO_SKILLS", false);
    }

    @Test
    void ownComposite_whenLearningServiceUnavailable_returns200UnavailableWhileSkillsStillWork() throws Exception {
        UUID owner = seedCandidateWithJava80AndSql60(false);
        when(learningTargetClient.find(owner)).thenReturn(Optional.empty());

        JsonNode composite = body(call(get("/profiles/me/composite"), Role.CANDIDATE, owner, null)
                .andExpect(status().isOk()));
        assertNullComposite(composite, null, null, true);

        JsonNode skills = body(call(get("/profiles/me/skills"), Role.CANDIDATE, owner, null)
                .andExpect(status().isOk()));
        assertThat(skills.isArray()).isTrue();
        assertThat(findSkill(skills, "JAVA").path("verifiedScore").decimalValue()).isEqualByComparingTo("80");
        assertThat(findSkill(skills, "SQL").path("verifiedScore").decimalValue()).isEqualByComparingTo("60");
    }

    @ParameterizedTest
    @EnumSource(Role.class)
    void profileComposite_whenPrivateProfile_returns404ForAllNonOwnerRolesIncludingAdmin(Role viewerRole)
            throws Exception {
        UUID owner = seedCandidateWithJava80AndSql60(false);
        UUID viewer = UUID.randomUUID();

        JsonNode privateError = body(call(get("/profiles/" + owner + "/composite"), viewerRole, viewer, null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.message").isNotEmpty()));

        JsonNode missingError = body(call(get("/profiles/" + UUID.randomUUID() + "/composite"), viewerRole, viewer, null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND")));

        assertThat(privateError).isEqualTo(missingError);
        verifyNoInteractions(learningTargetClient);
    }

    @Test
    void profileComposite_whenPublicApprovedProfile_returns200WithSameMetricsForStranger() throws Exception {
        UUID owner = seedCandidateWithJava80AndSql60(true);
        stubDefaultJavaBackendTarget(owner);
        UUID strangerCandidate = UUID.randomUUID();

        JsonNode composite = body(call(get("/profiles/" + owner + "/composite"), Role.CANDIDATE, strangerCandidate, null)
                .andExpect(status().isOk()));

        assertCompositeScore(composite, "46.666667", "FAIR", TARGET_NAME);
    }

    @Test
    void compositeEndpoints_withoutToken_return401() throws Exception {
        UUID owner = seedCandidateWithJava80AndSql60(true);

        mvc.perform(get("/profiles/me/composite"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.message").isNotEmpty());

        mvc.perform(get("/profiles/" + owner + "/composite"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.message").isNotEmpty());
    }

    @Test
    void ownComposite_withAdminToken_returns403() throws Exception {
        call(get("/profiles/me/composite"), Role.ADMIN, ADMIN, null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                .andExpect(jsonPath("$.message").isNotEmpty());
    }

    @Test
    void ownComposite_whenDuplicateSkillIds_countsEachDistinctSkillOnce() throws Exception {
        UUID owner = seedCandidateWithJava80AndSql60(false);
        when(learningTargetClient.find(owner))
                .thenReturn(Optional.of(new LearningTarget("POSITION", TARGET_NAME, List.of(javaId, javaId, sqlId))));

        JsonNode composite = body(call(get("/profiles/me/composite"), Role.CANDIDATE, owner, null)
                .andExpect(status().isOk()));

        assertCompositeScore(composite, "70.000000", "GOOD", TARGET_NAME);
    }

    // ---------- hàm dựng dữ liệu & gọi API ----------

    /**
     * Dựng ứng viên có JAVA 80 (EXAM JAVA01, ánh xạ riêng vào JAVA) và SQL 60 (LMS SQL01, ánh xạ riêng vào SQL),
     * kỹ năng GIT chưa có điểm xác thực.
     */
    private UUID seedCandidateWithJava80AndSql60(boolean publicApproved) {
        UUID userId = UUID.randomUUID();
        String suffix = userId.toString().substring(0, 8);
        jdbc.update("INSERT INTO public.users (id, email, full_name, role, lms_user_id) "
                        + "VALUES (?, ?, ?, 'CANDIDATE', ?)",
                userId, "candidate-" + suffix + "@rikkeijobs.test", "Nguyễn Văn An", "lms-" + suffix);

        String visibility = publicApproved ? "PUBLIC" : "PRIVATE";
        Timestamp consentAt = publicApproved ? Timestamp.from(RECORDED_AT) : null;
        jdbc.update("INSERT INTO profile.candidate_profiles (user_id, full_name, email, program, class_code, "
                        + "course_name, visibility, consent_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                userId, "Nguyễn Văn An", "candidate-" + suffix + "@rikkeijobs.test", TARGET_NAME,
                "JB-09", "Khoá 09", visibility, consentAt, Timestamp.from(RECORDED_AT));

        skillProfile.importVerifiedRecords(userId, List.of(
                new VerifiedSkillRecord(MappingSource.EXAM, "JAVA01", "exam-java-" + suffix,
                        "Bài thi Java", BigDecimal.valueOf(80), RECORDED_AT),
                new VerifiedSkillRecord(MappingSource.LMS, "SQL01", "lms-sql-" + suffix,
                        "Khoá học SQL", BigDecimal.valueOf(60), RECORDED_AT)));

        if (publicApproved) {
            jdbc.update("UPDATE profile.skill_profile_states SET consented = TRUE, approved = TRUE WHERE user_id = ?",
                    userId);
        }
        return userId;
    }

    private void stubDefaultJavaBackendTarget(UUID userId) {
        when(learningTargetClient.find(userId))
                .thenReturn(Optional.of(new LearningTarget("POSITION", TARGET_NAME, List.of(javaId, sqlId, gitId))));
    }

    private static void assertCompositeScore(
            JsonNode composite, String expectedScore, String expectedLevel, String expectedTargetName) {
        assertThat(composite.path("score").isNumber()).isTrue();
        assertThat(composite.path("score").decimalValue()).isEqualTo(new BigDecimal(expectedScore));
        assertThat(composite.path("level").asText()).isEqualTo(expectedLevel);
        assertThat(composite.path("targetName").asText()).isEqualTo(expectedTargetName);
        assertThat(composite.has("reason")).isTrue();
        assertThat(composite.path("reason").isNull()).isTrue();
        assertThat(composite.path("unavailable").isBoolean()).isTrue();
        assertThat(composite.path("unavailable").booleanValue()).isFalse();
    }

    private static void assertNullComposite(
            JsonNode composite, String expectedTargetName, String expectedReason, boolean expectedUnavailable) {
        assertThat(composite.has("score")).isTrue();
        assertThat(composite.path("score").isNull()).isTrue();
        assertThat(composite.has("level")).isTrue();
        assertThat(composite.path("level").isNull()).isTrue();
        assertThat(composite.has("targetName")).isTrue();
        if (expectedTargetName == null) {
            assertThat(composite.path("targetName").isNull()).isTrue();
        } else {
            assertThat(composite.path("targetName").asText()).isEqualTo(expectedTargetName);
        }
        assertThat(composite.has("reason")).isTrue();
        if (expectedReason == null) {
            assertThat(composite.path("reason").isNull()).isTrue();
        } else {
            assertThat(composite.path("reason").asText()).isEqualTo(expectedReason);
        }
        assertThat(composite.path("unavailable").isBoolean()).isTrue();
        assertThat(composite.path("unavailable").booleanValue()).isEqualTo(expectedUnavailable);
    }

    private static JsonNode findSkill(JsonNode skills, String code) {
        for (JsonNode item : skills) {
            if (code.equals(item.path("skill").path("code").asText())) {
                return item;
            }
        }
        throw new AssertionError("Không tìm thấy kỹ năng " + code + " trong " + skills);
    }

    private ResultActions call(MockHttpServletRequestBuilder request, Role role, UUID userId, Object payload)
            throws Exception {
        request.header("Authorization", "Bearer " + jwt.generateJwtToken(userId, role, null));
        if (payload != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(payload));
        }
        return mvc.perform(request);
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.copy()
                .setNodeFactory(JsonNodeFactory.withExactBigDecimals(true))
                .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
                .readTree(result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }
}
