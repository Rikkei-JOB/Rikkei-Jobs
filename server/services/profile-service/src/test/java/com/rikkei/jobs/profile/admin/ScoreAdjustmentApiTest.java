package com.rikkei.jobs.profile.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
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
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Kiểm thử API điểm chỉnh tay DG-03 M2 trên H2 (chế độ PostgreSQL). */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:dg03_score_adjustment_api;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "app.jwt.secret=test_secret_test_secret_test_secret_test_secret",
        "app.sync.nightly-cron=-",
        "app.sync.on-open-enabled=false",
        "logging.level.root=WARN",
        "app.profile.internal-service-key=nt12-test"
})
@AutoConfigureMockMvc
class ScoreAdjustmentApiTest {
    static final UUID CANDIDATE = UUID.fromString("12000000-0000-0000-0000-000000000001");
    static final UUID ADMIN = UUID.fromString("12000000-0000-0000-0000-000000000009");
    static final Instant RECORDED = Instant.parse("2026-10-20T01:00:00Z");

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;
    @Autowired SkillProfileService skillProfile;

    private UUID javaSkillId;

    @BeforeEach
    void reset() {
        for (String table : List.of("change_logs", "data_reports", "score_adjustments", "manual_overrides",
                "skill_evidences", "skill_scores", "external_records", "skill_profile_states", "candidate_profiles")) {
            jdbc.update("DELETE FROM profile." + table);
        }
        jdbc.update("UPDATE profile.skills SET active = TRUE");
        // Khôi phục trọng số nguồn về mặc định seed DG-03 (V23): LMS 30, EXAM 20, INTERNSHIP 25, MENTOR 25.
        jdbc.update("UPDATE profile.score_weights SET weight = CASE source WHEN 'LMS' THEN 30 WHEN 'EXAM' THEN 20 "
                + "WHEN 'INTERNSHIP' THEN 25 ELSE 25 END");

        jdbc.execute("CREATE TABLE IF NOT EXISTS public.users (id UUID PRIMARY KEY, email VARCHAR(255) NOT NULL, "
                + "full_name VARCHAR(255) NOT NULL, role VARCHAR(20) NOT NULL, lms_user_id VARCHAR(100) UNIQUE, "
                + "status VARCHAR(10) NOT NULL DEFAULT 'ACTIVE')");
        jdbc.update("DELETE FROM public.users");
        jdbc.update("INSERT INTO public.users (id, email, full_name, role, lms_user_id) VALUES (?, ?, ?, 'CANDIDATE', ?)",
                CANDIDATE, "candidate1@rikkeijobs.test", "Nguyễn Văn An", "lms-sv-001");
        jdbc.update("INSERT INTO profile.candidate_profiles (user_id, full_name, email, program, class_code, "
                        + "course_name, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
                CANDIDATE, "Nguyễn Văn An", "candidate1@rikkeijobs.test", "Java Backend", "JB-09", "Khoá 09",
                Timestamp.from(RECORDED));

        // JAVA: (LMS 85 × 30 + EXAM 80 × 20) / (30 + 20) = 83.
        skillProfile.importVerifiedRecords(CANDIDATE, List.of(
                new VerifiedSkillRecord(MappingSource.LMS, "JAVA01", "dg03-lms-java", "Lập trình Java",
                        BigDecimal.valueOf(85), RECORDED),
                new VerifiedSkillRecord(MappingSource.EXAM, "JAVA01", "dg03-exam-java", "Thi Java",
                        BigDecimal.valueOf(80), RECORDED)));
        javaSkillId = jdbc.queryForObject("SELECT id FROM profile.skills WHERE code = 'JAVA'", UUID.class);
    }

    @Test
    void missingReasonIs400() throws Exception {
        call(put(scorePath(CANDIDATE, javaSkillId)), Role.ADMIN, ADMIN, Map.of("score", 60))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.reason").exists());
    }

    @Test
    void blankReasonIs400() throws Exception {
        call(put(scorePath(CANDIDATE, javaSkillId)), Role.ADMIN, ADMIN, Map.of("score", 60, "reason", "   "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.reason").exists());
    }

    @Test
    void invalidScoreIs400() throws Exception {
        call(put(scorePath(CANDIDATE, javaSkillId)), Role.ADMIN, ADMIN, Map.of("score", 101, "reason", "Quá giới hạn"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.score").exists());

        call(put(scorePath(CANDIDATE, javaSkillId)), Role.ADMIN, ADMIN, Map.of("score", -1, "reason", "Điểm âm"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.score").exists());

        call(put(scorePath(CANDIDATE, javaSkillId)), Role.ADMIN, ADMIN, Map.of("reason", "Thiếu điểm"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.score").exists());
    }

    @Test
    void boundaryScoresAccepted() throws Exception {
        JsonNode zero = body(call(put(scorePath(CANDIDATE, javaSkillId)), Role.ADMIN, ADMIN,
                Map.of("score", 0, "reason", "Điểm biên dưới"))
                .andExpect(status().isOk()));
        assertThat(zero.path("newScore").decimalValue()).isEqualByComparingTo("0");

        JsonNode hundred = body(call(put(scorePath(CANDIDATE, javaSkillId)), Role.ADMIN, ADMIN,
                Map.of("score", 100, "reason", "Điểm biên trên"))
                .andExpect(status().isOk()));
        assertThat(hundred.path("newScore").decimalValue()).isEqualByComparingTo("100");
    }

    @Test
    void unknownUserOrSkillIs404() throws Exception {
        Map<String, Object> payload = Map.of("score", 60, "reason", "Phúc khảo");

        call(put(scorePath(UUID.randomUUID(), javaSkillId)), Role.ADMIN, ADMIN, payload)
                .andExpect(status().isNotFound());
        call(put(scorePath(CANDIDATE, UUID.randomUUID())), Role.ADMIN, ADMIN, payload)
                .andExpect(status().isNotFound());
    }

    @Test
    void nonAdminIs403AndAnonymousIs401() throws Exception {
        Map<String, Object> payload = Map.of("score", 60, "reason", "Phúc khảo");
        String path = scorePath(CANDIDATE, javaSkillId);

        for (Role role : List.of(Role.CANDIDATE, Role.STAFF)) {
            UUID caller = role == Role.CANDIDATE ? CANDIDATE : UUID.randomUUID();
            call(put(path), role, caller, payload).andExpect(status().isForbidden());
            call(delete(path), role, caller, null).andExpect(status().isForbidden());
            call(get(path + "/history"), role, caller, null).andExpect(status().isForbidden());
        }

        mvc.perform(put(path).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(payload)))
                .andExpect(status().isUnauthorized());
        mvc.perform(delete(path)).andExpect(status().isUnauthorized());
        mvc.perform(get(path + "/history")).andExpect(status().isUnauthorized());
    }

    @Test
    void setThenReadAsOwner() throws Exception {
        String reason = "Phúc khảo theo đơn 12/2026";
        JsonNode adjusted = body(call(put(scorePath(CANDIDATE, javaSkillId)), Role.ADMIN, ADMIN,
                Map.of("score", 60, "reason", reason))
                .andExpect(status().isOk()));
        assertThat(adjusted.path("oldScore").decimalValue()).isEqualByComparingTo("83");
        assertThat(adjusted.path("newScore").decimalValue()).isEqualByComparingTo("60");
        assertThat(adjusted.path("reason").asText()).isEqualTo(reason);

        JsonNode skills = body(call(get("/profiles/me/skills"), Role.CANDIDATE, CANDIDATE, null)
                .andExpect(status().isOk()));
        JsonNode javaSkill = findSkill(skills, "JAVA");
        assertThat(javaSkill).isNotNull();
        assertThat(javaSkill.path("verifiedScore").decimalValue()).isEqualByComparingTo("60");
        assertThat(javaSkill.path("level").asText()).isEqualTo("FAIR");
        assertThat(javaSkill.path("manual").path("score").decimalValue()).isEqualByComparingTo("60");
        assertThat(javaSkill.path("manual").path("reason").asText()).isEqualTo(reason);
    }

    @Test
    void historyListsAllChangesNewestFirst() throws Exception {
        String path = scorePath(CANDIDATE, javaSkillId);
        call(put(path), Role.ADMIN, ADMIN, Map.of("score", 60, "reason", "Chỉnh lần 1"))
                .andExpect(status().isOk());
        call(put(path), Role.ADMIN, ADMIN, Map.of("score", 70, "reason", "Chỉnh lần 2"))
                .andExpect(status().isOk());

        JsonNode history = body(call(get(path + "/history"), Role.ADMIN, ADMIN, null)
                .andExpect(status().isOk()));
        assertThat(history).hasSize(2);

        JsonNode newest = history.get(0);
        assertThat(newest.path("newScore").decimalValue()).isEqualByComparingTo("70");
        assertThat(newest.path("oldScore").decimalValue()).isEqualByComparingTo("60");
        assertThat(newest.path("removedAt").isNull()).isTrue();

        JsonNode older = history.get(1);
        assertThat(older.path("newScore").decimalValue()).isEqualByComparingTo("60");
        assertThat(older.path("oldScore").decimalValue()).isEqualByComparingTo("83");
        assertThat(older.path("removedAt").isNull()).isFalse();
        assertThat(older.path("removedAt").asText()).isNotBlank();
    }

    @Test
    void changeLogsRecorded() throws Exception {
        String reason = "Phúc khảo theo đơn 12/2026";
        call(put(scorePath(CANDIDATE, javaSkillId)), Role.ADMIN, ADMIN,
                Map.of("score", 60, "reason", reason))
                .andExpect(status().isOk());

        JsonNode page = body(call(get("/admin/change-logs?entity=SCORE_ADJUSTMENT"), Role.ADMIN, ADMIN, null)
                .andExpect(status().isOk()));
        List<JsonNode> items = StreamSupport.stream(page.path("items").spliterator(), false).toList();

        assertThat(items).singleElement().satisfies(log -> {
            assertThat(log.path("entity").asText()).isEqualTo("SCORE_ADJUSTMENT");
            assertThat(log.path("entityId").asText()).isEqualTo(CANDIDATE.toString());
            assertThat(log.path("field").asText()).isEqualTo("score:JAVA");
            assertThat(log.path("oldValue").asText()).isEqualTo("83");
            assertThat(log.path("newValue").asText()).isEqualTo("60");
            assertThat(log.path("reason").asText()).isEqualTo(reason);
            assertThat(log.path("adminId").asText()).isEqualTo(ADMIN.toString());
        });
    }

    @Test
    void deleteRestoresComputedScore() throws Exception {
        String path = scorePath(CANDIDATE, javaSkillId);
        call(put(path), Role.ADMIN, ADMIN, Map.of("score", 60, "reason", "Phúc khảo"))
                .andExpect(status().isOk());

        JsonNode removed = body(call(delete(path), Role.ADMIN, ADMIN, null)
                .andExpect(status().isOk()));
        assertThat(removed.path("newScore").decimalValue()).isEqualByComparingTo("60");
        assertThat(removed.path("removedAt").isNull()).isFalse();
        assertThat(removed.path("removedAt").asText()).isNotBlank();

        JsonNode skills = body(call(get("/profiles/me/skills"), Role.CANDIDATE, CANDIDATE, null)
                .andExpect(status().isOk()));
        JsonNode javaSkill = findSkill(skills, "JAVA");
        assertThat(javaSkill).isNotNull();
        assertThat(javaSkill.path("verifiedScore").decimalValue()).isEqualByComparingTo("83");
        assertThat(javaSkill.path("manual").isNull()).isTrue();

        call(delete(path), Role.ADMIN, ADMIN, null).andExpect(status().isNotFound());
    }

    @Test
    void adjustmentSurvivesWeightChangeRecompute() throws Exception {
        call(put(scorePath(CANDIDATE, javaSkillId)), Role.ADMIN, ADMIN,
                Map.of("score", 60, "reason", "Giữ điểm phúc khảo"))
                .andExpect(status().isOk());

        call(put("/admin/score-weights"), Role.ADMIN, ADMIN,
                weights(30, 30, 25, 15, "Điều chỉnh trọng số theo quy chế 2026"))
                .andExpect(status().isOk());

        JsonNode skills = body(call(get("/profiles/me/skills"), Role.CANDIDATE, CANDIDATE, null)
                .andExpect(status().isOk()));
        JsonNode javaSkill = findSkill(skills, "JAVA");
        assertThat(javaSkill).isNotNull();
        assertThat(javaSkill.path("verifiedScore").decimalValue()).isEqualByComparingTo("60");
    }

    // ---------- helpers ----------

    private static String scorePath(UUID userId, UUID skillId) {
        return "/admin/users/" + userId + "/skills/" + skillId + "/score";
    }

    private static Map<String, Object> weights(int lms, int exam, int internship, int mentor, String reason) {
        return Map.of("reason", reason, "weights", List.of(
                Map.of("source", "LMS", "weight", lms),
                Map.of("source", "EXAM", "weight", exam),
                Map.of("source", "INTERNSHIP", "weight", internship),
                Map.of("source", "MENTOR", "weight", mentor)));
    }

    private static JsonNode findSkill(JsonNode skills, String code) {
        for (JsonNode item : skills) {
            if (code.equals(item.path("skill").path("code").asText())) {
                return item;
            }
        }
        return null;
    }

    private ResultActions call(MockHttpServletRequestBuilder request, Role role, UUID user, Object body)
            throws Exception {
        request.header("Authorization", "Bearer " + jwt.generateJwtToken(user, role, null));
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        return mvc.perform(request);
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }
}
