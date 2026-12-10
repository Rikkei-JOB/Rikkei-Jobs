package com.rikkei.jobs.profile.service;

import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.profile.dto.SelfSkillRequest;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties = {
    "spring.datasource.url=${HS02_PHASE3_TEST_DB_URL:jdbc:h2:mem:dg02_merge_service;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1}",
    "spring.datasource.username=${HS02_PHASE3_TEST_DB_USER:sa}", "spring.datasource.password=${HS02_PHASE3_TEST_DB_PASSWORD:}",
    "app.jwt.secret=test_secret_test_secret_test_secret_test_secret", "logging.level.root=WARN", "debug=false"
})
class MergeSelfSkillsServiceTest {
    @Autowired SkillProfileService service;
    @Autowired JdbcTemplate jdbc;
    UUID user, java, sql, git, communication;

    @BeforeEach void setup() {
        user = UUID.randomUUID();
        java = skill("JAVA"); sql = skill("SQL"); git = skill("GIT"); communication = skill("COMMUNICATION");
    }

    @Test void mergeKeepsOtherSelfSkillsAndOverwritesGivenOnes() {
        service.replaceSelfSkills(user, List.of(req(java, "70"), req(sql, "50")));
        service.mergeSelfSkills(user, List.of(req(java, "90"), req(git, "60")));
        assertThat(self(java)).isEqualByComparingTo("90");
        assertThat(self(sql)).isEqualByComparingTo("50");
        assertThat(self(git)).isEqualByComparingTo("60");
        assertThat(count("select count(*) from profile.skill_evidences where user_id=? and source='SELF'", user)).isEqualTo(3);
        assertThat(count("select count(*) from profile.skill_evidences where user_id=? and source='SELF' "
            + "and (verified=true or external_record_id is not null)", user)).isZero();
    }

    @Test void mergeNeverTouchesVerifiedScoreLevelOrOtherEvidence() {
        jdbc.update("insert into profile.skill_evidences(id,user_id,skill_id,source,source_ref,title,score,weight,recorded_at,verified) "
            + "values (?,?,?,'EXAM','test-exam','Exam',82,1,CURRENT_TIMESTAMP,true)", UUID.randomUUID(), user, java);
        jdbc.update("insert into profile.skill_scores(user_id,skill_id,verified_score,level,updated_at) values (?,?,82,'GOOD',CURRENT_TIMESTAMP)", user, java);
        service.mergeSelfSkills(user, List.of(req(java, "65")));
        assertThat(jdbc.queryForObject("select verified_score from profile.skill_scores where user_id=? and skill_id=?",
            BigDecimal.class, user, java)).isEqualByComparingTo("82");
        assertThat(jdbc.queryForObject("select level from profile.skill_scores where user_id=? and skill_id=?",
            String.class, user, java)).isEqualTo("GOOD");
        assertThat(count("select count(*) from profile.skill_evidences where user_id=? and source='EXAM' and verified=true", user)).isEqualTo(1);
        assertThat(self(java)).isEqualByComparingTo("65");
    }

    @Test void mergeRejectsUnknownOrDuplicateSkillAndWritesNothing() {
        service.replaceSelfSkills(user, List.of(req(java, "70")));
        assertThatThrownBy(() -> service.mergeSelfSkills(user, List.of(req(UUID.randomUUID(), "10"))))
            .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.mergeSelfSkills(user, List.of(req(sql, "10"), req(sql, "20"))))
            .isInstanceOf(BadRequestException.class);
        assertThat(count("select count(*) from profile.skill_evidences where user_id=? and source='SELF'", user)).isEqualTo(1);
        assertThat(self(java)).isEqualByComparingTo("70");
        assertThat(count("select count(*) from profile.skill_scores where user_id=? and skill_id=?", user, sql)).isZero();
    }

    @Test void mergeKeepsLegacySelfScoreWithoutEvidence() {
        jdbc.update("insert into profile.skill_scores(user_id,skill_id,self_score,updated_at) values (?,?,40,CURRENT_TIMESTAMP)", user, communication);
        service.mergeSelfSkills(user, List.of(req(java, "70")));
        assertThat(self(communication)).isEqualByComparingTo("40");
        assertThat(self(java)).isEqualByComparingTo("70");
    }

    @Test void mergeKeepsLegacySelfScoreEvenWhenSkillDisabled() {
        UUID dsa = skill("DSA");
        // Kỹ năng DSA chỉ còn self_score sót (không có bằng chứng SELF) và đã bị admin tắt.
        jdbc.update("insert into profile.skill_scores(user_id,skill_id,self_score,updated_at) values (?,?,40,CURRENT_TIMESTAMP)", user, dsa);
        jdbc.update("update profile.skills set active=false where id=?", dsa);
        try {
            // Gửi tự đánh giá chỉ chấm kỹ năng khác: không bị guard NT-12 chặn, giữ nguyên self_score của DSA.
            service.mergeSelfSkills(user, List.of(req(java, "70")));
            assertThat(self(dsa)).isEqualByComparingTo("40");
            assertThat(self(java)).isEqualByComparingTo("70");
        } finally {
            jdbc.update("update profile.skills set active=true where id=?", dsa);
        }
    }

    @Test void concurrentMergeAndPutKeepEvidenceAndScoreConsistent() throws Exception {
        try (var executor = Executors.newFixedThreadPool(2)) {
            var start = new CountDownLatch(1);
            var a = executor.submit(() -> { start.await(); return service.mergeSelfSkills(user, List.of(req(java, "10"))); });
            var b = executor.submit(() -> { start.await(); return service.replaceSelfSkills(user, List.of(req(communication, "90"))); });
            start.countDown(); a.get(); b.get();
        }
        int selfScores = count("select count(*) from profile.skill_scores where user_id=? and self_score is not null", user);
        assertThat(selfScores).isBetween(1, 2);
        assertThat(count("select count(*) from profile.skill_evidences where user_id=? and source='SELF'", user)).isEqualTo(selfScores);
        assertThat(count("select count(*) from profile.skill_scores s join profile.skill_evidences e on e.user_id=s.user_id and e.skill_id=s.skill_id "
            + "where s.user_id=? and e.source='SELF' and e.score=s.self_score", user)).isEqualTo(selfScores);
    }

    UUID skill(String code) { return jdbc.queryForObject("select id from profile.skills where code=?", UUID.class, code); }
    SelfSkillRequest req(UUID id, String score) { return new SelfSkillRequest(id, new BigDecimal(score)); }
    Integer count(String sql, Object... args) { return jdbc.queryForObject(sql, Integer.class, args); }
    BigDecimal self(UUID skillId) {
        return jdbc.queryForObject("select self_score from profile.skill_scores where user_id=? and skill_id=?", BigDecimal.class, user, skillId);
    }
}
