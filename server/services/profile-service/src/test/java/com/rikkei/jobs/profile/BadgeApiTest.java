package com.rikkei.jobs.profile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.profile.dto.VerifiedSkillRecord;
import com.rikkei.jobs.profile.entity.MappingSource;
import com.rikkei.jobs.profile.service.SkillProfileService;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Kiểm thử API đọc huy hiệu DG-03 M3: quyền truy cập hồ sơ riêng tư/công khai, admin và tham số includeRevoked. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:dg03_badge_api;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "app.jwt.secret=test_secret_test_secret_test_secret_test_secret",
        "app.sync.nightly-cron=-",
        "app.sync.on-open-enabled=false",
        "spring.jpa.show-sql=false",
        "logging.level.root=WARN"
})
@AutoConfigureMockMvc
class BadgeApiTest {
    private static final UUID ADMIN = UUID.fromString("13000000-0000-0000-0000-000000000009");
    private static final Instant RECORDED_AT = Instant.parse("2026-10-20T08:00:00Z");

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired SkillProfileService skillProfile;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;

    private UUID javaSkillId;

    @BeforeEach
    void setUp() {
        cleanTables();
        jdbc.execute("CREATE TABLE IF NOT EXISTS public.users (id UUID PRIMARY KEY, email VARCHAR(255) NOT NULL, "
                + "full_name VARCHAR(255) NOT NULL, role VARCHAR(20) NOT NULL, lms_user_id VARCHAR(100) UNIQUE, "
                + "status VARCHAR(10) NOT NULL DEFAULT 'ACTIVE')");
        jdbc.update("DELETE FROM public.users");
        javaSkillId = jdbc.queryForObject("SELECT id FROM profile.skills WHERE code = 'JAVA'", UUID.class);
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
    void ownBadges_whenJavaScore90FromTwoSources_returnsActiveBadgeWithFullFields() throws Exception {
        UUID owner = seedCandidateWithJava90(false);

        JsonNode badges = body(call(get("/profiles/me/badges"), Role.CANDIDATE, owner, null)
                .andExpect(status().isOk()));

        assertThat(badges.isArray()).isTrue();
        assertThat(badges).hasSize(1);
        JsonNode javaBadge = badges.get(0);
        assertThat(javaBadge.path("badgeId").asText()).isNotBlank();
        assertThat(javaBadge.path("code").asText()).isEqualTo("JAVA_PROFICIENT");
        assertThat(javaBadge.path("name").asText()).isEqualTo("Java Thành thạo");
        assertThat(javaBadge.path("condition").asText()).isNotBlank().contains("JAVA", "85", "2");
        assertThat(Instant.parse(javaBadge.path("grantedAt").asText())).isNotNull();
        assertThat(javaBadge.has("revokedAt")).isTrue();
        assertThat(javaBadge.path("revokedAt").isNull()).isTrue();

        JsonNode viaUserRoute = body(call(get("/profiles/" + owner + "/badges"), Role.CANDIDATE, owner, null)
                .andExpect(status().isOk()));
        assertThat(viaUserRoute).isEqualTo(badges);
    }

    @Test
    void ownBadges_afterLoweringScoreTo60_hidesRevokedBadgeByDefault() throws Exception {
        UUID owner = seedCandidateWithJava90(false);
        lowerJavaScoreTo60AsAdmin(owner);

        JsonNode badges = body(call(get("/profiles/me/badges"), Role.CANDIDATE, owner, null)
                .andExpect(status().isOk()));

        assertThat(badges.isArray()).isTrue();
        assertThat(badges).isEmpty();
    }

    @Test
    void ownBadges_withIncludeRevoked_returnsActiveFirstThenRevoked() throws Exception {
        UUID owner = seedCandidateWithActiveIocAndRevokedJava(false);

        JsonNode badges = body(call(get("/profiles/me/badges?includeRevoked=true"), Role.CANDIDATE, owner, null)
                .andExpect(status().isOk()));

        assertThat(badges).hasSize(2);

        JsonNode activeFirst = badges.get(0);
        assertThat(activeFirst.path("code").asText()).isEqualTo("IOC_COMPLETED");
        assertThat(activeFirst.path("name").asText()).isEqualTo("Hoàn thành IOC");
        assertThat(activeFirst.path("condition").asText()).isNotBlank();
        assertThat(activeFirst.path("grantedAt").asText()).isNotBlank();
        assertThat(activeFirst.path("revokedAt").isNull()).isTrue();

        JsonNode revokedSecond = badges.get(1);
        assertThat(revokedSecond.path("code").asText()).isEqualTo("JAVA_PROFICIENT");
        assertThat(revokedSecond.path("name").asText()).isEqualTo("Java Thành thạo");
        assertThat(revokedSecond.path("condition").asText()).isNotBlank();
        Instant grantedAt = Instant.parse(revokedSecond.path("grantedAt").asText());
        assertThat(revokedSecond.path("revokedAt").isNull()).isFalse();
        Instant revokedAt = Instant.parse(revokedSecond.path("revokedAt").asText());
        assertThat(revokedAt).isAfterOrEqualTo(grantedAt);

        JsonNode viaUserRoute = body(
                call(get("/profiles/" + owner + "/badges?includeRevoked=true"), Role.CANDIDATE, owner, null)
                        .andExpect(status().isOk()));
        assertThat(viaUserRoute).isEqualTo(badges);
    }

    @ParameterizedTest
    @EnumSource(Role.class)
    void profileBadges_whenPrivateProfile_returns404ForAllNonOwnerRolesIncludingAdmin(Role viewerRole)
            throws Exception {
        UUID owner = seedCandidateWithJava90(false);
        UUID viewer = UUID.randomUUID();

        JsonNode privateError = body(call(get("/profiles/" + owner + "/badges"), viewerRole, viewer, null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.message").isNotEmpty()));

        JsonNode missingError = body(call(get("/profiles/" + UUID.randomUUID() + "/badges"), viewerRole, viewer, null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND")));

        assertThat(privateError).isEqualTo(missingError);

        call(get("/profiles/" + owner + "/badges?includeRevoked=true"), viewerRole, viewer, null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.message").isNotEmpty());
    }

    @Test
    void profileBadges_whenPublicApprovedProfile_strangerSeesActiveAndIncludeRevokedIsIgnored() throws Exception {
        UUID owner = seedCandidateWithActiveIocAndRevokedJava(true);
        UUID strangerCandidate = UUID.randomUUID();

        JsonNode defaultView = body(
                call(get("/profiles/" + owner + "/badges"), Role.CANDIDATE, strangerCandidate, null)
                        .andExpect(status().isOk()));
        assertSingleActiveIocBadge(defaultView);

        JsonNode withIncludeRevoked = body(
                call(get("/profiles/" + owner + "/badges?includeRevoked=true"), Role.CANDIDATE, strangerCandidate, null)
                        .andExpect(status().isOk()));
        assertSingleActiveIocBadge(withIncludeRevoked);

        JsonNode hrWithIncludeRevoked = body(
                call(get("/profiles/" + owner + "/badges?includeRevoked=true"), Role.HR, UUID.randomUUID(), null)
                        .andExpect(status().isOk()));
        assertSingleActiveIocBadge(hrWithIncludeRevoked);
    }

    @Test
    void badgeEndpoints_withoutToken_return401() throws Exception {
        UUID owner = seedCandidateWithJava90(true);

        mvc.perform(get("/profiles/me/badges"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.message").isNotEmpty());

        mvc.perform(get("/profiles/" + owner + "/badges"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.message").isNotEmpty());

        mvc.perform(get("/admin/users/" + owner + "/badges"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.message").isNotEmpty());
    }

    @Test
    void ownBadges_withAdminToken_returns403() throws Exception {
        call(get("/profiles/me/badges"), Role.ADMIN, ADMIN, null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                .andExpect(jsonPath("$.message").isNotEmpty());
    }

    @Test
    void adminUserBadges_onPrivateProfile_returnsActiveByDefaultAndIncludesRevokedWhenRequested() throws Exception {
        UUID owner = seedCandidateWithActiveIocAndRevokedJava(false);

        JsonNode activeOnly = body(call(get("/admin/users/" + owner + "/badges"), Role.ADMIN, ADMIN, null)
                .andExpect(status().isOk()));
        assertSingleActiveIocBadge(activeOnly);

        JsonNode withRevoked = body(
                call(get("/admin/users/" + owner + "/badges?includeRevoked=true"), Role.ADMIN, ADMIN, null)
                        .andExpect(status().isOk()));
        assertThat(withRevoked).hasSize(2);
        assertThat(withRevoked.get(0).path("code").asText()).isEqualTo("IOC_COMPLETED");
        assertThat(withRevoked.get(0).path("revokedAt").isNull()).isTrue();
        assertThat(withRevoked.get(1).path("code").asText()).isEqualTo("JAVA_PROFICIENT");
        assertThat(withRevoked.get(1).path("condition").asText()).isNotBlank();
        assertThat(withRevoked.get(1).path("grantedAt").asText()).isNotBlank();
        assertThat(withRevoked.get(1).path("revokedAt").isNull()).isFalse();
        assertThat(withRevoked.get(1).path("revokedAt").asText()).isNotBlank();
    }

    @Test
    void adminUserBadges_withCandidateToken_returns403() throws Exception {
        UUID owner = seedCandidateWithJava90(false);

        call(get("/admin/users/" + owner + "/badges"), Role.CANDIDATE, owner, null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                .andExpect(jsonPath("$.message").isNotEmpty());
    }

    @Test
    void adminUserBadges_whenUnknownUserId_returns404() throws Exception {
        call(get("/admin/users/" + UUID.randomUUID() + "/badges"), Role.ADMIN, ADMIN, null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.message").isNotEmpty());
    }

    // ---------- hàm dựng dữ liệu & gọi API ----------

    /**
     * Dựng ứng viên có JAVA 90 từ hai nguồn đã xác thực (LMS + EXAM) để được cấp JAVA_PROFICIENT.
     */
    private UUID seedCandidateWithJava90(boolean publicApproved) {
        UUID userId = UUID.randomUUID();
        String suffix = userId.toString().substring(0, 8);
        jdbc.update("INSERT INTO public.users (id, email, full_name, role, lms_user_id) "
                        + "VALUES (?, ?, ?, 'CANDIDATE', ?)",
                userId, "candidate-" + suffix + "@rikkeijobs.test", "Nguyễn Văn An", "lms-" + suffix);

        String visibility = publicApproved ? "PUBLIC" : "PRIVATE";
        Timestamp consentAt = publicApproved ? Timestamp.from(RECORDED_AT) : null;
        jdbc.update("INSERT INTO profile.candidate_profiles (user_id, full_name, email, program, class_code, "
                        + "course_name, visibility, consent_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                userId, "Nguyễn Văn An", "candidate-" + suffix + "@rikkeijobs.test", "Java Backend",
                "JB-09", "Khoá 09", visibility, consentAt, Timestamp.from(RECORDED_AT));

        skillProfile.importVerifiedRecords(userId, List.of(
                new VerifiedSkillRecord(MappingSource.LMS, "JAVA01", "lms-java-" + suffix,
                        "Khoá học Java", BigDecimal.valueOf(90), RECORDED_AT),
                new VerifiedSkillRecord(MappingSource.EXAM, "JAVA01", "exam-java-" + suffix,
                        "Bài thi Java", BigDecimal.valueOf(90), RECORDED_AT)));

        if (publicApproved) {
            jdbc.update("UPDATE profile.skill_profile_states SET consented = TRUE, approved = TRUE WHERE user_id = ?",
                    userId);
        }
        return userId;
    }

    /**
     * Dựng ứng viên được cấp JAVA_PROFICIENT (điểm 90 từ 2 nguồn), có thêm kỳ thực tập đạt IOC_COMPLETED (điểm 8),
     * sau đó admin hạ điểm JAVA xuống 60 qua API để JAVA_PROFICIENT bị thu hồi còn IOC_COMPLETED giữ hiệu lực.
     */
    private UUID seedCandidateWithActiveIocAndRevokedJava(boolean publicApproved) throws Exception {
        UUID userId = seedCandidateWithJava90(publicApproved);
        jdbc.update("INSERT INTO profile.internships (id, user_id, batch_id, final_score, synced_at) "
                        + "VALUES (?, ?, ?, ?, ?)",
                UUID.randomUUID(), userId, "IOC-JB-2026-09", BigDecimal.valueOf(8), Timestamp.from(RECORDED_AT));
        lowerJavaScoreTo60AsAdmin(userId);
        return userId;
    }

    private void lowerJavaScoreTo60AsAdmin(UUID userId) throws Exception {
        String path = "/admin/users/" + userId + "/skills/" + javaSkillId + "/score";
        call(put(path), Role.ADMIN, ADMIN, Map.of("score", 60, "reason", "Hạ điểm phúc khảo để kiểm thử thu hồi"))
                .andExpect(status().isOk());
    }

    private static void assertSingleActiveIocBadge(JsonNode badges) {
        assertThat(badges.isArray()).isTrue();
        assertThat(badges).hasSize(1);
        JsonNode badge = badges.get(0);
        assertThat(badge.path("code").asText()).isEqualTo("IOC_COMPLETED");
        assertThat(badge.path("name").asText()).isEqualTo("Hoàn thành IOC");
        assertThat(badge.path("condition").asText()).isNotBlank();
        assertThat(badge.path("grantedAt").asText()).isNotBlank();
        assertThat(badge.path("revokedAt").isNull()).isTrue();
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
        return json.readTree(result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }
}
