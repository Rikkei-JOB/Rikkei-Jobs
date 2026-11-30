package com.rikkei.jobs.profile;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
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

/** DN-03: danh sách ứng viên công khai cho company-service tìm người hợp với JD. */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:dn03_public_candidates;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa", "spring.datasource.password=",
    "app.jwt.secret=test_secret_test_secret_test_secret_test_secret",
    "app.profile.internal-service-key=candidates-test",
    "logging.level.root=WARN", "debug=false"
})
@AutoConfigureMockMvc
class InternalPublicCandidateApiTest {

    private static final String PATH = "/internal/profiles/public-candidates";
    private static final String KEY = "candidates-test";
    private static final UUID JAVA = UUID.fromString("00000000-0000-0000-0001-000000000001");
    private static final UUID SPRING = UUID.fromString("00000000-0000-0000-0001-000000000002");
    private static final UUID SQL = UUID.fromString("00000000-0000-0000-0001-000000000003");

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void clean() {
        jdbc.update("delete from profile.skill_scores");
        jdbc.update("delete from profile.candidate_profiles");
    }

    private String bearer() {
        return "Bearer " + jwt.generateJwtToken(UUID.randomUUID(), Role.HR, UUID.randomUUID());
    }

    /** Hồ sơ công khai hợp lệ: PUBLIC, có đồng ý, chưa rút. */
    private UUID savePublic(String name) {
        return saveProfile(name, "PUBLIC", true, false);
    }

    private UUID saveProfile(String name, String visibility, boolean consented, boolean withdrawn) {
        UUID user = UUID.randomUUID();
        jdbc.update("""
            insert into profile.candidate_profiles
              (user_id, full_name, dob, gender, phone, email, address, avatar_url, headline, summary,
               program, class_code, course_name, visibility, updated_at, consent_at, consent_withdrawn_at)
            values (?,?,null,null,'0912345678','%s@rikkei.test','So 1 Duy Tan','/avatars/a.png',
                    'Fresher Java','Gioi thieu','IOC','K62-CNTT','Java 2026',?,current_timestamp,%s,%s)
            """.formatted(name.toLowerCase(),
                consented ? "current_timestamp" : "null",
                withdrawn ? "current_timestamp" : "null"),
            user, name, visibility);
        return user;
    }

    private void saveScore(UUID user, UUID skill, String verified) {
        jdbc.update("insert into profile.skill_scores(user_id, skill_id, verified_score, self_score, level, updated_at) "
            + "values (?,?," + verified + ",null," + (verified.equals("null") ? "null" : "'GOOD'") + ",current_timestamp)",
            user, skill);
    }

    private ResultActions call(String query) throws Exception {
        return mvc.perform(get(PATH + query).header("Authorization", bearer()).header("X-Internal-Key", KEY));
    }

    @Test
    void returnsOnlyPublicCandidates() throws Exception {
        UUID visible = savePublic("Cong Khai");
        saveScore(visible, JAVA, "82.5");
        UUID privateProfile = saveProfile("Rieng Tu", "PRIVATE", true, false);
        saveScore(privateProfile, JAVA, "90");
        UUID withdrawn = saveProfile("Da Rut", "PUBLIC", true, true);
        saveScore(withdrawn, JAVA, "90");
        UUID noConsent = saveProfile("Chua Dong Y", "PUBLIC", false, false);
        saveScore(noConsent, JAVA, "90");

        call("")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(1))
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].userId").value(visible.toString()));
    }

    @Test
    void returnsNoContactFields() throws Exception {
        UUID user = savePublic("Cong Khai");
        saveScore(user, JAVA, "82.5");

        call("")
            .andExpect(status().isOk())
            .andExpect(content().string(Matchers.not(Matchers.containsString("@rikkei.test"))))
            .andExpect(content().string(Matchers.not(Matchers.containsString("0912345678"))))
            .andExpect(content().string(Matchers.not(Matchers.containsString("Duy Tan"))))
            .andExpect(jsonPath("$.items[0].email").doesNotExist())
            .andExpect(jsonPath("$.items[0].phone").doesNotExist())
            .andExpect(jsonPath("$.items[0].dob").doesNotExist())
            .andExpect(jsonPath("$.items[0].address").doesNotExist());
    }

    @Test
    void mapsClassCodeToClassName() throws Exception {
        UUID user = savePublic("Cong Khai");
        saveScore(user, JAVA, "82.5");

        call("")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].className").value("K62-CNTT"))
            .andExpect(jsonPath("$.items[0].program").value("IOC"))
            .andExpect(jsonPath("$.items[0].headline").value("Fresher Java"))
            .andExpect(jsonPath("$.items[0].avatarUrl").value("/avatars/a.png"))
            .andExpect(jsonPath("$.items[0].fullName").value("Cong Khai"));
    }

    @Test
    void filtersBySkillIdsWithAny() throws Exception {
        UUID hasJava = savePublic("Co Java");
        saveScore(hasJava, JAVA, "80");
        UUID hasSqlOnly = savePublic("Chi Co Sql");
        saveScore(hasSqlOnly, SQL, "70");

        call("?skillIds=" + JAVA + "," + SPRING)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(1))
            .andExpect(jsonPath("$.items[0].userId").value(hasJava.toString()));
    }

    @Test
    void returnsEverySkillOfAMatchedCandidate() throws Exception {
        UUID user = savePublic("Co Java");
        saveScore(user, JAVA, "80");
        saveScore(user, SQL, "70");

        call("?skillIds=" + JAVA)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].skills.length()").value(2));
    }

    @Test
    void skipsUnknownSkillIds() throws Exception {
        UUID user = savePublic("Co Java");
        saveScore(user, JAVA, "80");

        call("?skillIds=" + UUID.randomUUID() + "," + JAVA)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(1))
            .andExpect(jsonPath("$.items[0].userId").value(user.toString()));
    }

    @Test
    void omitsNullVerifiedScore() throws Exception {
        UUID user = savePublic("Co Java");
        saveScore(user, JAVA, "80");
        saveScore(user, SPRING, "null");

        call("")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].skills.length()").value(1))
            .andExpect(jsonPath("$.items[0].skills[0].skillId").value(JAVA.toString()))
            .andExpect(jsonPath("$.items[0].skills[0].verifiedScore").value(80));
    }

    @Test
    void truncatedFalseWhenExactlyAtLimit() throws Exception {
        for (int i = 0; i < 3; i++) {
            saveScore(savePublic("Ung Vien " + i), JAVA, "80");
        }

        call("?limit=3")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(3))
            .andExpect(jsonPath("$.items.length()").value(3))
            .andExpect(jsonPath("$.truncated").value(false));
    }

    @Test
    void truncatedTrueWhenOverLimit() throws Exception {
        for (int i = 0; i < 4; i++) {
            saveScore(savePublic("Ung Vien " + i), JAVA, "80");
        }

        call("?limit=3")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(3))
            .andExpect(jsonPath("$.truncated").value(true));
    }

    /** Pre-flight Ruling 1: Task 8 cần biết một người còn công khai hay không bằng đúng một lời gọi. */
    @Test
    void filtersByUserIds() throws Exception {
        UUID wanted = savePublic("Can Tim");
        saveScore(wanted, JAVA, "80");
        UUID other = savePublic("Nguoi Khac");
        saveScore(other, JAVA, "90");

        call("?userIds=" + wanted)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(1))
            .andExpect(jsonPath("$.items[0].userId").value(wanted.toString()));
    }

    @Test
    void userIdsOfNonPublicCandidateGivesEmpty() throws Exception {
        UUID hidden = saveProfile("Rieng Tu", "PRIVATE", true, false);
        saveScore(hidden, JAVA, "80");

        call("?userIds=" + hidden)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(0))
            .andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void publicCandidateWithoutScoresIsStillListed() throws Exception {
        UUID user = savePublic("Chua Co Ky Nang");

        call("")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(1))
            .andExpect(jsonPath("$.items[0].userId").value(user.toString()))
            .andExpect(jsonPath("$.items[0].skills.length()").value(0));
    }

    @Test
    void wrongOrMissingKeyIs401() throws Exception {
        mvc.perform(get(PATH).header("Authorization", bearer()).header("X-Internal-Key", "wrong"))
            .andExpect(status().isUnauthorized());
        mvc.perform(get(PATH).header("Authorization", bearer()))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void missingJwtIs401() throws Exception {
        mvc.perform(get(PATH).header("X-Internal-Key", KEY)).andExpect(status().isUnauthorized());
    }
}
