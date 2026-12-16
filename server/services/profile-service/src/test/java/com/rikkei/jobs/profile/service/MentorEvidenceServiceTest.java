package com.rikkei.jobs.profile.service;

import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.profile.dto.MentorSkillRecord;
import com.rikkei.jobs.profile.dto.SkillProfileView;
import com.rikkei.jobs.profile.entity.*;
import com.rikkei.jobs.profile.repository.*;
import com.rikkei.jobs.profile.service.SkillScoreCalculator.ScoreEvidence;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

@DataJpaTest(showSql = false, properties = {
        "spring.datasource.url=jdbc:h2:mem:dg01_mentor;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.sql.init.mode=never",
        "debug=false",
        "logging.level.root=WARN"
})
@org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase(replace =
        org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase.Replace.NONE)
@Import({SkillProfileService.class, com.rikkei.jobs.profile.service.badge.BadgeService.class, com.rikkei.jobs.profile.service.badge.BadgeRuleParser.class, com.rikkei.jobs.profile.mapper.BadgeMapper.class, MentorEvidenceServiceTest.FixedClockConfiguration.class, SkillScoreCalculator.class,
        CompositeScoreCalculator.class, com.rikkei.jobs.profile.mapper.ScoreAdjustmentMapper.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class MentorEvidenceServiceTest {
    private static final Instant NOW = Instant.parse("2026-11-30T00:00:00Z");
    private static final Instant RECORDED_AT = Instant.parse("2026-11-20T08:00:00Z");

    @Autowired SkillProfileService service;
    @Autowired SkillEvidenceRepository evidences;
    @Autowired SkillScoreRepository scores;
    @Autowired SkillProfileStateRepository states;
    @Autowired SkillScoreCalculator calculator;

    @TestConfiguration
    static class FixedClockConfiguration {
        @Bean Clock skillProfileClock() { return Clock.fixed(NOW, ZoneOffset.UTC); }
    }

    @Test
    void writesVerifiedMentorEvidenceAndRecomputesLikeCalculator() {
        UUID user = UUID.randomUUID();
        var result = service.importMentorEvidence(user, "ev-1", List.of(rec("JAVA", "90", "1", "ev-1:java")));

        assertThat(evidences.findAllByUserId(user)).singleElement().satisfies(e -> {
            assertThat(e.getSource()).isEqualTo(EvidenceSource.MENTOR);
            assertThat(e.isVerified()).isTrue();
            assertThat(e.getExternalRecordId()).isNull();
        });
        BigDecimal expected = calculator.calculate(
                List.of(new ScoreEvidence(new BigDecimal("90"), BigDecimal.ONE, RECORDED_AT, true)), NOW).verifiedScore();
        assertThat(expected).isNotNull();
        assertThat(find(result, "JAVA").verifiedScore()).isEqualByComparingTo(expected);
    }

    @Test
    void sameEvaluationRefReplacesGroupWithoutDuplicates() {
        UUID user = UUID.randomUUID();
        service.importMentorEvidence(user, "ev-2",
                List.of(rec("JAVA", "90", "1", "ev-2:java"), rec("SQL", "70", "1", "ev-2:sql")));
        var result = service.importMentorEvidence(user, "ev-2", List.of(rec("JAVA", "60", "1", "ev-2:java")));

        assertThat(evidences.findAllByUserId(user)).singleElement()
                .satisfies(e -> assertThat(e.getScore()).isEqualByComparingTo("60"));
        BigDecimal expected = calculator.calculate(
                List.of(new ScoreEvidence(new BigDecimal("60"), BigDecimal.ONE, RECORDED_AT, true)), NOW).verifiedScore();
        assertThat(find(result, "JAVA").verifiedScore()).isEqualByComparingTo(expected);
        assertThat(result).extracting(v -> v.skill().code()).doesNotContain("SQL");
    }

    @Test
    void emptyRecordsRemoveOnlyThatGroupAndRevertScore() {
        UUID user = UUID.randomUUID();
        service.importMentorEvidence(user, "ev-3", List.of(rec("JAVA", "90", "1", "ev-3:java")));
        service.importMentorEvidence(user, "ev-4", List.of(rec("SQL", "80", "1", "ev-4:sql")));
        var result = service.importMentorEvidence(user, "ev-3", List.of());

        assertThat(evidences.findAllByUserId(user)).extracting(SkillEvidence::getSourceRef).containsExactly("ev-4:sql");
        assertThat(result).extracting(v -> v.skill().code()).containsExactly("SQL");
        assertThat(scores.findAllByIdUserId(user)).hasSize(1);
    }

    @Test
    void unknownSkillCodeIsRejected() {
        UUID user = UUID.randomUUID();
        assertThatThrownBy(() -> service.importMentorEvidence(user, "ev-5", List.of(rec("NOPE", "90", "1", "ev-5:x"))))
                .isInstanceOf(BadRequestException.class);
        assertThat(evidences.findAllByUserId(user)).isEmpty();
    }

    @Test
    void userWithoutProfileStateGetsOne() {
        UUID user = UUID.randomUUID();
        assertThatCode(() -> service.importMentorEvidence(user, "ev-6", List.of())).doesNotThrowAnyException();
        assertThat(states.findById(user)).isPresent();
    }

    private static MentorSkillRecord rec(String code, String score, String weight, String ref) {
        return new MentorSkillRecord(code, new BigDecimal(score), new BigDecimal(weight), "Mentor " + code, RECORDED_AT, ref);
    }

    private static SkillProfileView find(List<SkillProfileView> views, String code) {
        return views.stream().filter(v -> v.skill().code().equals(code)).findFirst().orElseThrow();
    }
}
