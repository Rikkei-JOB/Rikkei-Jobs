package com.rikkei.jobs.profile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.profile.service.SkillProfileService;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** NT-16: "ai thay đổi từ mốc X" cho company-service giữ bản sao ứng viên công khai. */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:nt16_candidate_changes;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa", "spring.datasource.password=",
    "app.jwt.secret=test_secret_test_secret_test_secret_test_secret",
    "app.profile.internal-service-key=changes-test",
    "app.sync.nightly-cron=-", "app.sync.on-open-enabled=false",
    "logging.level.root=WARN", "debug=false"
})
@AutoConfigureMockMvc
class PublicCandidateChangesApiTest {

    private static final String PATH = "/internal/profiles/public-candidates/changes";
    private static final String KEY = "changes-test";
    private static final UUID JAVA = UUID.fromString("00000000-0000-0000-0001-000000000001");
    private static final Instant T1 = Instant.parse("2026-11-20T01:00:00Z");
    private static final Instant T2 = Instant.parse("2026-11-21T01:00:00Z");
    private static final Instant T3 = Instant.parse("2026-11-22T01:00:00Z");

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;
    @Autowired SkillProfileService skillProfile;

    @BeforeEach
    void clean() {
        jdbc.update("delete from profile.skill_scores");
        jdbc.update("delete from profile.skill_profile_states");
        jdbc.update("delete from profile.candidate_profiles");
    }

    private UUID profile(UUID user, String name, String visibility, Instant updatedAt) {
        jdbc.update("""
            insert into profile.candidate_profiles
              (user_id, full_name, phone, email, address, avatar_url, headline, program, class_code, course_name,
               visibility, updated_at, consent_at)
            values (?,?,'0912345678','lienhe@rikkei.test','So 1 Duy Tan','/a.png','Fresher Java','IOC','K62','Java',?,?,?)
            """, user, name, visibility, Timestamp.from(updatedAt), Timestamp.from(updatedAt));
        return user;
    }

    private UUID profile(String name, String visibility, Instant updatedAt) {
        return profile(UUID.randomUUID(), name, visibility, updatedAt);
    }

    private void score(UUID user, String verified) {
        jdbc.update("insert into profile.skill_scores(user_id, skill_id, verified_score, level, updated_at) "
            + "values (?,?,?,'GOOD',current_timestamp)", user, JAVA, new java.math.BigDecimal(verified));
    }

    private ResultActions call(String query) throws Exception {
        return mvc.perform(get(PATH + query)
            .header("Authorization", "Bearer " + jwt.generateJwtToken(UUID.randomUUID(), Role.HR, UUID.randomUUID()))
            .header("X-Internal-Key", KEY));
    }

    @Test
    void returnsChangedPublicCandidatesWithSkillsAndHidesOthersDetails() throws Exception {
        UUID visible = profile("Cong Khai", "PUBLIC", T2);
        score(visible, "82.5");
        UUID hidden = profile("Rieng Tu", "PRIVATE", T2);
        score(hidden, "90");

        call("?since=" + T1).andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(2))
            .andExpect(jsonPath("$.hasMore").value(false))
            .andExpect(jsonPath("$.items[?(@.userId=='" + visible + "')].publicCandidate").value(true))
            .andExpect(jsonPath("$.items[?(@.userId=='" + visible + "')].skills[0].verifiedScore").value(82.5))
            .andExpect(jsonPath("$.items[?(@.userId=='" + hidden + "')].publicCandidate").value(false))
            .andExpect(jsonPath("$.items[?(@.userId=='" + hidden + "')].fullName").value(Matchers.contains(Matchers.nullValue())))
            .andExpect(content().string(Matchers.not(Matchers.containsString("lienhe@rikkei.test"))))
            .andExpect(content().string(Matchers.not(Matchers.containsString("0912345678"))));
    }

    @Test
    void onlyReturnsChangesAfterSince() throws Exception {
        profile("Cu", "PUBLIC", T1);
        UUID fresh = profile("Moi", "PUBLIC", T3);

        call("?since=" + T2).andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].userId").value(fresh.toString()));
    }

    /** Seed tạo cả nghìn hồ sơ cùng một thời điểm: lấy tiếp theo (changedAt, userId) không bỏ sót ai. */
    @Test
    void pagesThroughCandidatesSharingTheSameTimestamp() throws Exception {
        for (int i = 0; i < 3; i++) {
            profile("Cung Luc " + i, "PUBLIC", T2);
        }
        JsonNode first = body(call("?since=" + T1 + "&limit=2"));
        assertThat(first.path("items")).hasSize(2);
        assertThat(first.path("hasMore").asBoolean()).isTrue();
        JsonNode last = first.path("items").get(1);

        JsonNode second = body(call("?since=" + last.path("changedAt").asText() + "&afterUserId="
            + last.path("userId").asText() + "&limit=2"));
        assertThat(second.path("items")).hasSize(1);
        assertThat(second.path("hasMore").asBoolean()).isFalse();
        assertThat(second.path("items").get(0).path("userId").asText())
            .isNotIn(first.path("items").get(0).path("userId").asText(), last.path("userId").asText());
    }

    /** Hồ sơ không đổi nhưng điểm kỹ năng vừa tính lại vẫn được báo (kể cả khi kỹ năng bị xoá hẳn). */
    @Test
    void reportsCandidateWhoseSkillsWereRecomputed() throws Exception {
        UUID user = profile("Diem Moi", "PUBLIC", T1);
        jdbc.update("insert into profile.skill_profile_states(user_id, consented, approved, skills_changed_at)"
            + " values (?, true, true, ?)", user, Timestamp.from(T3));

        call("?since=" + T2).andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].userId").value(user.toString()))
            .andExpect(jsonPath("$.items[0].changedAt").value(Matchers.startsWith("2026-11-22T01:00")));
    }

    @Test
    void recomputeStampsSkillsChangedAt() {
        UUID user = profile("Tinh Lai", "PUBLIC", T1);
        skillProfile.recomputeSkills(user);

        Timestamp stamped = jdbc.queryForObject("select skills_changed_at from profile.skill_profile_states where user_id = ?",
            Timestamp.class, user);
        assertThat(stamped).isNotNull();
    }

    @Test
    void wrongKeyIs401() throws Exception {
        mvc.perform(get(PATH)
                .header("Authorization", "Bearer " + jwt.generateJwtToken(UUID.randomUUID(), Role.HR, UUID.randomUUID()))
                .header("X-Internal-Key", "sai"))
            .andExpect(status().isUnauthorized());
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }
}
