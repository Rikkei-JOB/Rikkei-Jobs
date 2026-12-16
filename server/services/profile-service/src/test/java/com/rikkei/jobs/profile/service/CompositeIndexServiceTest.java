package com.rikkei.jobs.profile.service;

import com.rikkei.jobs.profile.client.LearningTargetClient;
import com.rikkei.jobs.profile.client.LearningTargetClient.LearningTarget;
import com.rikkei.jobs.profile.dto.CompositeIndexView;
import com.rikkei.jobs.profile.entity.Skill;
import com.rikkei.jobs.profile.entity.SkillLevel;
import com.rikkei.jobs.profile.entity.SkillScore;
import com.rikkei.jobs.profile.entity.SkillScoreId;
import com.rikkei.jobs.profile.repository.SkillRepository;
import com.rikkei.jobs.profile.repository.SkillScoreRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest(showSql = false, properties = {
        "spring.datasource.url=jdbc:h2:mem:dg03_composite_index;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.sql.init.mode=never",
        "spring.jpa.show-sql=false",
        "debug=false",
        "logging.level.root=WARN",
        "logging.level.org.hibernate.SQL=WARN"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({
        CompositeIndexService.class,
        SkillScoreCalculator.class,
        CompositeIndexServiceTest.StubLearningTargetConfiguration.class
})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class CompositeIndexServiceTest {

    private static final Instant UPDATED_AT = Instant.parse("2026-11-01T00:00:00Z");
    private static final String TARGET_NAME = "Lập trình viên Java Backend";

    @Autowired
    private CompositeIndexService service;

    @Autowired
    private SkillRepository skills;

    @Autowired
    private SkillScoreRepository scores;

    @Autowired
    private SkillScoreCalculator calculator;

    @Autowired
    private StubLearningTargetClient client;

    @TestConfiguration
    static class StubLearningTargetConfiguration {
        @Bean
        StubLearningTargetClient learningTargetClient() {
            return new StubLearningTargetClient();
        }
    }

    /** Client giả trong bộ nhớ để kiểm thử không cần kết nối mạng. */
    static class StubLearningTargetClient implements LearningTargetClient {
        private Optional<LearningTarget> response = Optional.empty();
        private boolean calledInsideTransaction;

        void willReturn(Optional<LearningTarget> response) {
            this.response = response;
            this.calledInsideTransaction = false;
        }

        boolean wasCalledInsideTransaction() {
            return calledInsideTransaction;
        }

        @Override
        public Optional<LearningTarget> find(UUID userId) {
            this.calledInsideTransaction = TransactionSynchronizationManager.isActualTransactionActive();
            return response;
        }
    }

    @BeforeEach
    void resetClient() {
        client.willReturn(Optional.empty());
    }

    @Test
    void compute_positionWithMissingSkill_countsMissingSkillAsZero() {
        UUID user = UUID.randomUUID();
        saveScore(user, "JAVA", "80", null);
        saveScore(user, "SQL", "60", null);
        client.willReturn(Optional.of(new LearningTarget(
                "POSITION", TARGET_NAME, List.of(skillId("JAVA"), skillId("SQL"), skillId("GIT")))));

        CompositeIndexView result = service.compute(user);

        assertThat(result).isEqualTo(new CompositeIndexView(
                new BigDecimal("46.666667"), SkillLevel.FAIR, TARGET_NAME, null, false));
        assertThat(client.wasCalledInsideTransaction()).isFalse();
    }

    @Test
    void compute_skillWithNullVerifiedScoreOnlySelfScore_countsAsZero() {
        UUID user = UUID.randomUUID();
        saveScore(user, "JAVA", "80", null);
        saveScore(user, "SQL", "60", null);
        saveScore(user, "GIT", null, "95");
        client.willReturn(Optional.of(new LearningTarget(
                "POSITION", TARGET_NAME, List.of(skillId("JAVA"), skillId("SQL"), skillId("GIT")))));

        CompositeIndexView result = service.compute(user);

        assertThat(result).isEqualTo(new CompositeIndexView(
                new BigDecimal("46.666667"), SkillLevel.FAIR, TARGET_NAME, null, false));
    }

    @Test
    void compute_allThreeSkillsNinety_returnsNinetyAndExcellent() {
        UUID user = UUID.randomUUID();
        saveScore(user, "JAVA", "90", null);
        saveScore(user, "SQL", "90", null);
        saveScore(user, "GIT", "90", null);
        client.willReturn(Optional.of(new LearningTarget(
                "POSITION", TARGET_NAME, List.of(skillId("JAVA"), skillId("SQL"), skillId("GIT")))));

        CompositeIndexView result = service.compute(user);

        assertThat(result).isEqualTo(new CompositeIndexView(
                new BigDecimal("90.000000"), SkillLevel.EXCELLENT, TARGET_NAME, null, false));
    }

    @Test
    void compute_levelFromUnroundedAverage_keepsFairWhenRoundedScoreReachesSeventy() {
        UUID user = UUID.randomUUID();
        saveScore(user, "JAVA", "69.999999", null);
        saveScore(user, "SQL", "70.000000", null);
        client.willReturn(Optional.of(new LearningTarget(
                "POSITION", TARGET_NAME, List.of(skillId("JAVA"), skillId("SQL")))));

        CompositeIndexView result = service.compute(user);

        assertThat(result).isEqualTo(new CompositeIndexView(
                new BigDecimal("70.000000"), SkillLevel.FAIR, TARGET_NAME, null, false));
    }

    @Test
    void compute_levelFromUnroundedAverage_returnsExcellentAtEightyFiveBoundary() {
        UUID user = UUID.randomUUID();
        saveScore(user, "JAVA", "84.9", null);
        saveScore(user, "SQL", "85.1", null);
        client.willReturn(Optional.of(new LearningTarget(
                "POSITION", TARGET_NAME, List.of(skillId("JAVA"), skillId("SQL")))));

        CompositeIndexView result = service.compute(user);

        assertThat(result).isEqualTo(new CompositeIndexView(
                new BigDecimal("85.000000"), SkillLevel.EXCELLENT, TARGET_NAME, null, false));
    }

    @Test
    void compute_duplicateSkillIds_countsEachDistinctSkillOnce() {
        UUID user = UUID.randomUUID();
        saveScore(user, "JAVA", "80", null);
        saveScore(user, "SQL", "40", null);
        client.willReturn(Optional.of(new LearningTarget(
                "POSITION", TARGET_NAME, List.of(skillId("JAVA"), skillId("JAVA"), skillId("SQL")))));

        CompositeIndexView result = service.compute(user);

        assertThat(result).isEqualTo(new CompositeIndexView(
                new BigDecimal("60.000000"), SkillLevel.FAIR, TARGET_NAME, null, false));
    }

    @Test
    void compute_noTarget_returnsNoTargetReason() {
        UUID user = UUID.randomUUID();
        client.willReturn(Optional.of(new LearningTarget(null, null, List.of())));

        CompositeIndexView result = service.compute(user);

        assertThat(result).isEqualTo(new CompositeIndexView(
                null, null, null, "NO_TARGET", false));
    }

    @Test
    void compute_jobTarget_returnsJobTargetReason() {
        UUID user = UUID.randomUUID();
        client.willReturn(Optional.of(new LearningTarget("JOB", null, List.of())));

        CompositeIndexView result = service.compute(user);

        assertThat(result).isEqualTo(new CompositeIndexView(
                null, null, null, "JOB_TARGET", false));
    }

    @Test
    void compute_positionWithoutSkills_returnsNoSkillsWithTargetName() {
        UUID user = UUID.randomUUID();
        client.willReturn(Optional.of(new LearningTarget("POSITION", "Quản lý dự án", List.of())));

        CompositeIndexView result = service.compute(user);

        assertThat(result).isEqualTo(new CompositeIndexView(
                null, null, "Quản lý dự án", "NO_SKILLS", false));
    }

    @Test
    void compute_clientReturnsEmpty_returnsUnavailable() {
        UUID user = UUID.randomUUID();
        client.willReturn(Optional.empty());

        CompositeIndexView result = service.compute(user);

        assertThat(result).isEqualTo(new CompositeIndexView(
                null, null, null, null, true));
    }

    @Test
    void compute_userWithoutAnySkillScores_returnsZeroAndBasic() {
        UUID user = UUID.randomUUID();
        client.willReturn(Optional.of(new LearningTarget(
                "POSITION", TARGET_NAME, List.of(skillId("JAVA"), skillId("SQL")))));

        CompositeIndexView result = service.compute(user);

        assertThat(result).isEqualTo(new CompositeIndexView(
                new BigDecimal("0.000000"), SkillLevel.BASIC, TARGET_NAME, null, false));
    }

    private UUID skillId(String code) {
        return skills.findByCode(code).map(Skill::getId).orElseThrow();
    }

    private void saveScore(UUID userId, String skillCode, String verifiedScore, String selfScore) {
        SkillScore row = new SkillScore();
        row.setId(new SkillScoreId(userId, skillId(skillCode)));
        BigDecimal verified = verifiedScore == null ? null : new BigDecimal(verifiedScore);
        row.setVerifiedScore(verified);
        row.setSelfScore(selfScore == null ? null : new BigDecimal(selfScore));
        row.setLevel(verified == null ? null : calculator.levelOf(verified, BigDecimal.ONE));
        row.setUpdatedAt(UPDATED_AT);
        scores.save(row);
    }
}
