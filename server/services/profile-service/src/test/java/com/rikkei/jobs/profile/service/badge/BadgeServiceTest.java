package com.rikkei.jobs.profile.service.badge;

import com.rikkei.jobs.profile.dto.BadgeView;
import com.rikkei.jobs.profile.entity.EvidenceSource;
import com.rikkei.jobs.profile.entity.Internship;
import com.rikkei.jobs.profile.entity.Skill;
import com.rikkei.jobs.profile.entity.SkillEvidence;
import com.rikkei.jobs.profile.entity.SkillScore;
import com.rikkei.jobs.profile.entity.SkillScoreId;
import com.rikkei.jobs.profile.entity.UserBadge;
import com.rikkei.jobs.profile.mapper.BadgeMapper;
import com.rikkei.jobs.profile.repository.BadgeRepository;
import com.rikkei.jobs.profile.repository.InternshipRepository;
import com.rikkei.jobs.profile.repository.SkillEvidenceRepository;
import com.rikkei.jobs.profile.repository.SkillRepository;
import com.rikkei.jobs.profile.repository.SkillScoreRepository;
import com.rikkei.jobs.profile.repository.UserBadgeRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest(showSql = false, properties = {
        "spring.datasource.url=jdbc:h2:mem:dg03badge;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.sql.init.mode=never",
        "spring.jpa.show-sql=false",
        "debug=false",
        "logging.level.root=WARN",
        "logging.level.org.hibernate.SQL=WARN"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({BadgeService.class, BadgeRuleParser.class, BadgeMapper.class, BadgeServiceTest.FixedClockConfiguration.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class BadgeServiceTest {

    @TestConfiguration
    static class FixedClockConfiguration {
        @Bean
        Clock skillProfileClock() {
            return Clock.fixed(Instant.parse("2026-11-11T00:00:00Z"), ZoneOffset.UTC);
        }
    }

    @Autowired BadgeService service;
    @Autowired BadgeRepository badges;
    @Autowired UserBadgeRepository userBadges;
    @Autowired SkillRepository skills;
    @Autowired SkillScoreRepository scores;
    @Autowired SkillEvidenceRepository evidences;
    @Autowired InternshipRepository internships;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager txManager;

    private void evaluate(UUID user) {
        new TransactionTemplate(txManager).executeWithoutResult(s -> service.evaluate(user));
    }

    private UUID javaId() {
        return skills.findByCode("JAVA").map(Skill::getId).orElseThrow();
    }

    private void score(UUID user, String value) {
        SkillScore s = new SkillScore();
        s.setId(new SkillScoreId(user, javaId()));
        s.setVerifiedScore(value == null ? null : new BigDecimal(value));
        s.setLevel(value == null ? null : com.rikkei.jobs.profile.entity.SkillLevel.EXCELLENT);
        s.setUpdatedAt(Instant.parse("2026-11-01T00:00:00Z"));
        scores.save(s);
    }

    private void evidence(UUID user, EvidenceSource source, boolean verified) {
        SkillEvidence e = new SkillEvidence();
        e.setUserId(user);
        e.setSkillId(javaId());
        e.setSource(source);
        e.setSourceRef("ref-" + UUID.randomUUID());
        e.setTitle("Bằng chứng " + source);
        e.setScore(new BigDecimal("90"));
        e.setWeight(source == EvidenceSource.MENTOR ? new BigDecimal("0.000001") : BigDecimal.ONE);
        e.setRecordedAt(Instant.parse("2026-10-20T08:00:00Z"));
        e.setVerified(verified && source != EvidenceSource.SELF);
        evidences.save(e);
    }

    private void internship(UUID user, String finalScore) {
        Internship i = new Internship();
        i.setId(UUID.randomUUID());
        i.setUserId(user);
        i.setBatchId("B-" + UUID.randomUUID());
        i.setFinalScore(finalScore == null ? null : new BigDecimal(finalScore));
        i.setSyncedAt(Instant.parse("2026-11-01T00:00:00Z"));
        internships.save(i);
    }

    private UUID badgeId(String code) {
        return badges.findByCode(code).orElseThrow().getId();
    }

    private List<UserBadge> rows(UUID user, String badgeCode) {
        UUID id = badgeId(badgeCode);
        return userBadges.findAllByUserId(user).stream().filter(b -> b.getBadgeId().equals(id)).toList();
    }

    private long active(UUID user, String badgeCode) {
        return rows(user, badgeCode).stream().filter(b -> b.getRevokedAt() == null).count();
    }

    private UUID javaReady(String score) {
        UUID user = UUID.randomUUID();
        score(user, score);
        evidence(user, EvidenceSource.LMS, true);
        evidence(user, EvidenceSource.EXAM, true);
        return user;
    }

    @Test
    void grantsJavaBadgeWhenScoreAndSourcesMet() {
        UUID user = javaReady("86");
        evaluate(user);
        assertThat(rows(user, "JAVA_PROFICIENT")).hasSize(1);
        assertThat(active(user, "JAVA_PROFICIENT")).isEqualTo(1);
        assertThat(rows(user, "JAVA_PROFICIENT").get(0).getGrantedAt()).isEqualTo(Instant.parse("2026-11-11T00:00:00Z"));
    }

    @Test
    void doesNotGrantWithSingleSource() {
        UUID user = UUID.randomUUID();
        score(user, "90");
        evidence(user, EvidenceSource.LMS, true);
        evaluate(user);
        assertThat(rows(user, "JAVA_PROFICIENT")).isEmpty();
    }

    @Test
    void selfOnlySkillNeverGrants() {
        UUID user = UUID.randomUUID();
        score(user, null);
        evidence(user, EvidenceSource.SELF, true);
        evaluate(user);
        assertThat(rows(user, "JAVA_PROFICIENT")).isEmpty();
    }

    @Test
    void countsZeroWeightSourceAsSource() {
        UUID user = UUID.randomUUID();
        score(user, "90");
        evidence(user, EvidenceSource.LMS, true);
        evidence(user, EvidenceSource.MENTOR, true);
        evaluate(user);
        assertThat(active(user, "JAVA_PROFICIENT")).isEqualTo(1);
    }

    @Test
    void revokesWhenScoreDropsButKeepsRow() {
        UUID user = javaReady("90");
        evaluate(user);
        score(user, "80");
        evaluate(user);
        assertThat(rows(user, "JAVA_PROFICIENT")).hasSize(1);
        assertThat(rows(user, "JAVA_PROFICIENT").get(0).getRevokedAt()).isNotNull();
        assertThat(active(user, "JAVA_PROFICIENT")).isZero();
    }

    @Test
    void regrantCreatesNewRow() {
        UUID user = javaReady("90");
        evaluate(user);
        score(user, "80");
        evaluate(user);
        score(user, "90");
        evaluate(user);
        assertThat(rows(user, "JAVA_PROFICIENT")).hasSize(2);
        assertThat(active(user, "JAVA_PROFICIENT")).isEqualTo(1);
        assertThat(rows(user, "JAVA_PROFICIENT")).filteredOn(b -> b.getRevokedAt() != null).hasSize(1);
    }

    @Test
    void evaluateTwiceDoesNotDuplicate() {
        UUID user = javaReady("90");
        evaluate(user);
        evaluate(user);
        assertThat(rows(user, "JAVA_PROFICIENT")).hasSize(1);
        assertThat(active(user, "JAVA_PROFICIENT")).isEqualTo(1);
    }

    @Test
    void grantsIocBadgeAtFinalScoreSeven() {
        UUID seven = UUID.randomUUID();
        internship(seven, "7");
        evaluate(seven);
        assertThat(active(seven, "IOC_COMPLETED")).isEqualTo(1);

        UUID below = UUID.randomUUID();
        internship(below, "6.99");
        evaluate(below);
        assertThat(rows(below, "IOC_COMPLETED")).isEmpty();

        UUID none = UUID.randomUUID();
        internship(none, null);
        evaluate(none);
        assertThat(rows(none, "IOC_COMPLETED")).isEmpty();
    }

    @Test
    void invalidRuleIsSkippedAndKeepsHeldBadge() {
        UUID user = javaReady("90");
        evaluate(user);
        var badge = badges.findByCode("JAVA_PROFICIENT").orElseThrow();
        String original = badge.getRule();
        try {
            badge.setRule("{\"type\":\"NOPE\"}");
            badges.saveAndFlush(badge);
            evaluate(user);
            assertThat(active(user, "JAVA_PROFICIENT")).isEqualTo(1);
        } finally {
            badge.setRule(original);
            badges.saveAndFlush(badge);
        }
    }

    @Test
    void listOrdersActiveFirstAndHonoursIncludeRevoked() {
        UUID user = javaReady("90");
        internship(user, "8");
        evaluate(user);
        // Thu hồi Java, giữ IOC.
        score(user, "80");
        evaluate(user);

        List<BadgeView> current = service.list(user, false);
        assertThat(current).extracting(BadgeView::code).containsExactly("IOC_COMPLETED");

        List<BadgeView> all = service.list(user, true);
        assertThat(all).extracting(BadgeView::code).containsExactly("IOC_COMPLETED", "JAVA_PROFICIENT");
        BadgeView java = all.get(1);
        assertThat(java.revokedAt()).isNotNull();
        assertThat(java.condition()).contains("85").contains("2");
    }

    @Test
    void evaluateOutsideTransactionFails() {
        assertThatThrownBy(() -> service.evaluate(UUID.randomUUID()))
                .isInstanceOf(IllegalTransactionStateException.class);
    }
}
