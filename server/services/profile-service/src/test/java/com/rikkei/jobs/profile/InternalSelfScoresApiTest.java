package com.rikkei.jobs.profile;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:dg02_self_api;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa", "spring.datasource.password=",
    "app.jwt.secret=test_secret_test_secret_test_secret_test_secret",
    "app.profile.internal-service-key=self-test",
    "logging.level.root=WARN", "debug=false"
})
@AutoConfigureMockMvc
class InternalSelfScoresApiTest {
    private static final String INTERNAL_KEY = "self-test";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JwtUtils jwt;
    @Autowired ObjectMapper json;

    UUID owner, java, sql, git, communication;

    @BeforeEach
    void setup() {
        owner = UUID.randomUUID();
        java = skill("JAVA");
        sql = skill("SQL");
        git = skill("GIT");
        communication = skill("COMMUNICATION");
    }

    @AfterEach
    void restoreActiveSkills() {
        // Khôi phục cờ active cho mọi kỹ năng phòng trường hợp test dừng giữa chừng.
        jdbc.update("update profile.skills set active=true where active=false");
    }

    @Test
    void mergeKeepsExistingSelfAndReturnsFullView() throws Exception {
        putSelf(owner, "[" + putEntry(java, "70") + "," + putEntry(sql, "50") + "]");

        JsonNode view = merge(owner, "[" + entry(java, "90") + "," + entry(git, "60") + "]");

        assertThat(view.size()).isEqualTo(3);
        Map<String, BigDecimal> returnedSelf = new HashMap<>();
        for (JsonNode item : view) {
            returnedSelf.put(item.path("skill").path("code").asText(), item.path("selfScore").decimalValue());
            assertThat(item.path("verifiedScore").isNull()).isTrue();
        }
        assertThat(returnedSelf.get("JAVA")).isEqualByComparingTo("90");
        assertThat(returnedSelf.get("SQL")).isEqualByComparingTo("50");
        assertThat(returnedSelf.get("GIT")).isEqualByComparingTo("60");

        assertThat(number("select self_score from profile.skill_scores where user_id=? and skill_id=?", owner, java))
            .isEqualByComparingTo("90");
        assertThat(number("select self_score from profile.skill_scores where user_id=? and skill_id=?", owner, sql))
            .isEqualByComparingTo("50");
        assertThat(number("select self_score from profile.skill_scores where user_id=? and skill_id=?", owner, git))
            .isEqualByComparingTo("60");
        assertThat(count("select count(*) from profile.skill_evidences where user_id=? and source='SELF'", owner))
            .isEqualTo(3);
    }

    @Test
    void verifiedAndOtherUserUntouched() throws Exception {
        UUID other = UUID.randomUUID();
        seedVerified(owner);
        seedVerified(other);
        putSelf(other, "[" + putEntry(sql, "45") + "]");

        List<Map<String, Object>> otherScoresBefore = jdbc.queryForList(
            "select skill_id, verified_score, self_score, level, updated_at from profile.skill_scores where user_id=? order by skill_id",
            other);
        List<Map<String, Object>> otherEvidencesBefore = jdbc.queryForList(
            "select id, skill_id, source, source_ref, score, verified, recorded_at from profile.skill_evidences where user_id=? order by id",
            other);

        JsonNode view = merge(owner, "[" + entry(java, "75") + "," + entry(git, "60") + "]");

        JsonNode javaNode = findByCode(view, "JAVA");
        assertThat(javaNode.path("verifiedScore").decimalValue()).isEqualByComparingTo("82");
        assertThat(javaNode.path("selfScore").decimalValue()).isEqualByComparingTo("75");

        assertThat(number("select verified_score from profile.skill_scores where user_id=? and skill_id=?", owner, java))
            .isEqualByComparingTo("82");
        assertThat(jdbc.queryForObject("select level from profile.skill_scores where user_id=? and skill_id=?",
            String.class, owner, java)).isEqualTo("GOOD");
        assertThat(count("select count(*) from profile.skill_evidences where user_id=? and source='EXAM' and verified=true", owner))
            .isEqualTo(1);

        List<Map<String, Object>> otherScoresAfter = jdbc.queryForList(
            "select skill_id, verified_score, self_score, level, updated_at from profile.skill_scores where user_id=? order by skill_id",
            other);
        List<Map<String, Object>> otherEvidencesAfter = jdbc.queryForList(
            "select id, skill_id, source, source_ref, score, verified, recorded_at from profile.skill_evidences where user_id=? order by id",
            other);
        assertThat(otherScoresAfter).isEqualTo(otherScoresBefore);
        assertThat(otherEvidencesAfter).isEqualTo(otherEvidencesBefore);
    }

    @Test
    void canonicalSelfEvidenceOnly() throws Exception {
        String body = "[" + entry(java, "80") + "," + entry(sql, "65") + "]";
        merge(owner, body);
        merge(owner, body);

        assertThat(count("select count(*) from profile.skill_evidences where user_id=?", owner)).isEqualTo(2);
        assertThat(count("select count(*) from profile.skill_evidences where user_id=? and source='SELF'", owner)).isEqualTo(2);

        List<Map<String, Object>> rows = jdbc.queryForList(
            "select verified, external_record_id, source_ref, weight from profile.skill_evidences where user_id=? and source='SELF'",
            owner);
        assertThat(rows).hasSize(2).allSatisfy(row -> {
            assertThat(row.get("verified")).isEqualTo(false);
            assertThat(row.get("external_record_id")).isNull();
            assertThat(row.get("source_ref")).isEqualTo("self");
            assertThat(new BigDecimal(row.get("weight").toString())).isEqualByComparingTo("1");
        });
    }

    @Test
    void boundaryScores0And100Accepted() throws Exception {
        JsonNode view = merge(owner, "[" + entry(java, "0") + "," + entry(sql, "100") + "]");

        assertThat(findByCode(view, "JAVA").path("selfScore").decimalValue()).isEqualByComparingTo("0");
        assertThat(findByCode(view, "SQL").path("selfScore").decimalValue()).isEqualByComparingTo("100");
        assertThat(number("select self_score from profile.skill_scores where user_id=? and skill_id=?", owner, java))
            .isEqualByComparingTo("0");
        assertThat(number("select self_score from profile.skill_scores where user_id=? and skill_id=?", owner, sql))
            .isEqualByComparingTo("100");
    }

    @Test
    void invalidRequestsReturn400AndWriteNothing() throws Exception {
        // Tạo sẵn 1 kỹ năng tự khai để kiểm chứng lỗi không làm mất hay ghi đè một phần dữ liệu hiện có.
        merge(owner, "[" + entry(java, "70") + "]");

        String[] invalidBodies = {
            "[" + entry(UUID.randomUUID(), "50") + "]",
            "[" + entry(java, "30") + "," + entry(UUID.randomUUID(), "50") + "]",
            "[" + entry(sql, "40") + "," + entry(sql, "60") + "]",
            "[" + entry(sql, "-1") + "]",
            "[" + entry(sql, "100.000001") + "]",
            "[" + entry(sql, "50.1234567") + "]",
            "[" + entry(sql, "\"abc\"") + "]",
            "[null]",
            "[" + entry(sql, "40") + ",null]",
            "[]"
        };

        for (String body : invalidBodies) {
            mvc.perform(post(path(owner))
                    .header("Authorization", bearer(owner))
                    .header("X-Internal-Key", INTERNAL_KEY)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body))
                .andExpect(status().isBadRequest());

            assertThat(count("select count(*) from profile.skill_evidences where user_id=? and source='SELF'", owner))
                .as("Số bằng chứng SELF không được đổi với body: %s", body)
                .isEqualTo(1);
            assertThat(number("select self_score from profile.skill_scores where user_id=? and skill_id=?", owner, java))
                .isEqualByComparingTo("70");
            assertThat(count("select count(*) from profile.skill_scores where user_id=? and skill_id=?", owner, sql))
                .isZero();
        }
    }

    @Test
    void unknownJsonFieldsAreIgnored() throws Exception {
        UUID anotherUser = UUID.randomUUID();
        String payload = "[{\"skillId\":\"" + java + "\",\"score\":85,"
            + "\"userId\":\"" + anotherUser + "\",\"verified\":true,\"source\":\"EXAM\"}]";

        JsonNode view = merge(owner, payload);

        assertThat(view.size()).isEqualTo(1);
        JsonNode item = view.get(0);
        assertThat(item.path("selfScore").decimalValue()).isEqualByComparingTo("85");
        assertThat(item.path("verifiedScore").isNull()).isTrue();
        assertThat(item.path("evidences").get(0).path("source").asText()).isEqualTo("SELF");
        assertThat(item.path("evidences").get(0).path("verified").asBoolean()).isFalse();

        assertThat(count("select count(*) from profile.skill_evidences where user_id=? and verified=true", owner))
            .isZero();
        assertThat(count("select count(*) from profile.skill_evidences where user_id=?", anotherUser))
            .isZero();
        assertThat(count("select count(*) from profile.skill_scores where user_id=?", anotherUser))
            .isZero();
    }

    @Test
    void inactiveSkillRejectedUnlessAlreadySelfSkilled() throws Exception {
        // owner đã tự khai communication trước khi kỹ năng bị ngừng sử dụng.
        merge(owner, "[" + entry(communication, "50") + "]");
        UUID freshUser = UUID.randomUUID();

        jdbc.update("update profile.skills set active=false where id=?", communication);
        try {
            // Chọn mới kỹ năng đã tắt → 400 và không ghi gì.
            mvc.perform(post(path(freshUser))
                    .header("Authorization", bearer(freshUser))
                    .header("X-Internal-Key", INTERNAL_KEY)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("[" + entry(communication, "60") + "]"))
                .andExpect(status().isBadRequest());
            assertThat(count("select count(*) from profile.skill_evidences where user_id=? and source='SELF'", freshUser))
                .isZero();

            // Ứng viên đã khai kỹ năng đó từ trước vẫn được gộp với điểm mới → 200.
            JsonNode updated = merge(owner, "[" + entry(communication, "85") + "," + entry(java, "70") + "]");
            assertThat(findByCode(updated, "COMMUNICATION").path("selfScore").decimalValue()).isEqualByComparingTo("85");
            assertThat(findByCode(updated, "JAVA").path("selfScore").decimalValue()).isEqualByComparingTo("70");
            assertThat(number("select self_score from profile.skill_scores where user_id=? and skill_id=?", owner, communication))
                .isEqualByComparingTo("85");
        } finally {
            jdbc.update("update profile.skills set active=true where id=?", communication);
        }
    }

    private JsonNode merge(UUID user, String body) throws Exception {
        return json.readTree(mvc.perform(post(path(user))
                .header("Authorization", bearer(user))
                .header("X-Internal-Key", INTERNAL_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString());
    }

    private void putSelf(UUID user, String body) throws Exception {
        mvc.perform(put("/profiles/me/self-skills")
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isOk());
    }

    private JsonNode findByCode(JsonNode array, String code) {
        for (JsonNode node : array) {
            if (code.equals(node.path("skill").path("code").asText())) {
                return node;
            }
        }
        throw new AssertionError("Không tìm thấy kỹ năng " + code + " trong phản hồi: " + array);
    }

    private static String path(UUID user) {
        return "/internal/profiles/" + user + "/self-scores";
    }

    private String bearer(UUID user) {
        return "Bearer " + jwt.generateJwtToken(user, Role.CANDIDATE, null);
    }

    private UUID skill(String code) {
        return jdbc.queryForObject("select id from profile.skills where code=?", UUID.class, code);
    }

    String entry(UUID id, String score) {
        return "{\"skillId\":\"" + id + "\",\"score\":" + score + "}";
    }

    private String putEntry(UUID id, String score) {
        return "{\"skillId\":\"" + id + "\",\"selfScore\":" + score + "}";
    }

    Integer count(String sqlQuery, Object... args) {
        return jdbc.queryForObject(sqlQuery, Integer.class, args);
    }

    BigDecimal number(String sqlQuery, Object... args) {
        return jdbc.queryForObject(sqlQuery, BigDecimal.class, args);
    }

    void seedVerified(UUID user) {
        jdbc.update("insert into profile.skill_evidences(id,user_id,skill_id,source,source_ref,title,score,weight,recorded_at,verified) "
            + "values (?,?,?,'EXAM','test-exam','Exam',82,1,CURRENT_TIMESTAMP,true)", UUID.randomUUID(), user, java);
        jdbc.update("insert into profile.skill_scores(user_id,skill_id,verified_score,level,updated_at) "
            + "values (?,?,82,'GOOD',CURRENT_TIMESTAMP)", user, java);
    }
}
