package com.rikkei.jobs.profile.service;

import com.rikkei.jobs.profile.config.SyncProperties;
import com.rikkei.jobs.profile.dto.SkillProfileView;
import com.rikkei.jobs.profile.dto.admin.AdminDtos.ScoreWeightItem;
import com.rikkei.jobs.profile.dto.admin.AdminDtos.UpdateScoreWeightsRequest;
import com.rikkei.jobs.profile.entity.EvidenceSource;
import com.rikkei.jobs.profile.entity.Skill;
import com.rikkei.jobs.profile.entity.SkillEvidence;
import com.rikkei.jobs.profile.entity.SkillLevel;
import com.rikkei.jobs.profile.repository.SkillEvidenceRepository;
import com.rikkei.jobs.profile.repository.SkillRepository;
import com.rikkei.jobs.profile.service.admin.ChangeLogService;
import com.rikkei.jobs.profile.service.admin.ScoreWeightApplyService;
import com.rikkei.jobs.profile.service.admin.ScoreWeightService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Kiểm thử nghiệm thu công thức gộp điểm theo nguồn và cập nhật trọng số (DG-03 M1).
 *
 * <ul>
 *   <li>Trọng số mặc định 30/20/25/25 (LMS/EXAM/INTERNSHIP/MENTOR), không có INTERNSHIP:
 *       {@code (85×30 + 80×20 + 70×25)/(30+20+25) = 5900/75 = 78.666667} (bậc {@code GOOD}).</li>
 *   <li>Đổi trọng số sang 30/30/25/15:
 *       {@code (85×30 + 80×30 + 70×15)/(30+30+15) = 6000/75 = 80} (bậc {@code GOOD}).</li>
 * </ul>
 */
@DataJpaTest(showSql = false, properties = {
        "spring.datasource.url=jdbc:h2:mem:dg03acceptance;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.sql.init.mode=never",
        "spring.jpa.show-sql=false",
        "debug=false",
        "logging.level.root=WARN",
        "logging.level.org.hibernate.SQL=WARN",
        "logging.level.org.hibernate.engine.jdbc.spi.SqlExceptionHelper=OFF"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({
        SkillProfileService.class, com.rikkei.jobs.profile.service.badge.BadgeService.class, com.rikkei.jobs.profile.service.badge.BadgeRuleParser.class, com.rikkei.jobs.profile.mapper.BadgeMapper.class, com.rikkei.jobs.profile.mapper.ScoreAdjustmentMapper.class,
        SkillScoreCalculator.class,
        CompositeScoreCalculator.class,
        ScoreWeightApplyService.class,
        ScoreWeightService.class,
        ChangeLogService.class,
        CompositeAcceptanceTest.FixedClockConfiguration.class
})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class CompositeAcceptanceTest {
    private static final Instant RECORDED_AT = Instant.parse("2026-10-20T08:00:00Z");
    private static final UUID ADMIN = UUID.randomUUID();

    @Autowired SkillProfileService profiles;
    @Autowired ScoreWeightApplyService applyService;
    @Autowired ScoreWeightService weightService;
    @Autowired SkillRepository skills;
    @Autowired SkillEvidenceRepository evidences;

    @TestConfiguration
    @EnableConfigurationProperties(SyncProperties.class)
    static class FixedClockConfiguration {
        @Bean
        Clock skillProfileClock() {
            return Clock.fixed(Instant.parse("2026-11-11T00:00:00Z"), ZoneOffset.UTC);
        }
    }

    /** Đưa trọng số về mặc định 30/20/25/25 để các bài kiểm thử độc lập với nhau. */
    @AfterEach
    void restoreDefaultWeights() {
        weightService.update(weightsRequest(30, 20, 25, 25, "Khôi phục trọng số mặc định sau kiểm thử"), ADMIN);
    }

    @Test
    void handWorkedExampleMatchesService() {
        UUID user = saveUserWithThreeJavaEvidences();

        profiles.recomputeScores(user);
        SkillProfileView java = find(profiles.getSkills(user), "JAVA");

        // (85×30 + 80×20 + 70×25)/(30+20+25) = 5900/75 = 78.666667.
        assertThat(java.verifiedScore()).isEqualByComparingTo("78.666667");
        assertThat(java.level()).isEqualTo(SkillLevel.GOOD);
        assertThat(java.sources()).hasSize(3).satisfiesExactly(
                lms -> {
                    assertThat(lms.source()).isEqualTo(EvidenceSource.LMS);
                    assertThat(lms.score()).isEqualByComparingTo("85");
                    assertThat(lms.weight()).isEqualByComparingTo("30");
                    assertThat(lms.share()).isEqualByComparingTo("34");
                },
                exam -> {
                    assertThat(exam.source()).isEqualTo(EvidenceSource.EXAM);
                    assertThat(exam.score()).isEqualByComparingTo("80");
                    assertThat(exam.weight()).isEqualByComparingTo("20");
                    assertThat(exam.share()).isEqualByComparingTo("21.333333");
                },
                mentor -> {
                    assertThat(mentor.source()).isEqualTo(EvidenceSource.MENTOR);
                    assertThat(mentor.score()).isEqualByComparingTo("70");
                    assertThat(mentor.weight()).isEqualByComparingTo("25");
                    assertThat(mentor.share()).isEqualByComparingTo("23.333333");
                }
        );
    }

    @Test
    void changingWeightsChangesIndex() {
        UUID user = saveUserWithThreeJavaEvidences();
        profiles.recomputeScores(user);
        assertThat(find(profiles.getSkills(user), "JAVA").verifiedScore()).isEqualByComparingTo("78.666667");

        applyService.updateAndRecompute(
                weightsRequest(30, 30, 25, 15, "Đổi trọng số nguồn để nghiệm thu công thức DG-03"),
                ADMIN);

        SkillProfileView java = find(profiles.getSkills(user), "JAVA");
        // (85×30 + 80×30 + 70×15)/(30+30+15) = 6000/75 = 80.
        assertThat(java.verifiedScore()).isEqualByComparingTo("80");
        assertThat(java.level()).isEqualTo(SkillLevel.GOOD);
        assertThat(java.sources()).hasSize(3).satisfiesExactly(
                lms -> {
                    assertThat(lms.source()).isEqualTo(EvidenceSource.LMS);
                    assertThat(lms.weight()).isEqualByComparingTo("30");
                    assertThat(lms.share()).isEqualByComparingTo("34");
                },
                exam -> {
                    assertThat(exam.source()).isEqualTo(EvidenceSource.EXAM);
                    assertThat(exam.weight()).isEqualByComparingTo("30");
                    assertThat(exam.share()).isEqualByComparingTo("32");
                },
                mentor -> {
                    assertThat(mentor.source()).isEqualTo(EvidenceSource.MENTOR);
                    assertThat(mentor.weight()).isEqualByComparingTo("15");
                    assertThat(mentor.share()).isEqualByComparingTo("14");
                }
        );
    }

    private UUID saveUserWithThreeJavaEvidences() {
        UUID user = UUID.randomUUID();
        Skill java = skills.findByCode("JAVA").orElseThrow();
        evidences.saveAllAndFlush(List.of(
                evidence(user, java.getId(), EvidenceSource.LMS, "lms-java", "Khoá học Java", "85"),
                evidence(user, java.getId(), EvidenceSource.EXAM, "exam-java", "Bài thi Java", "80"),
                evidence(user, java.getId(), EvidenceSource.MENTOR, "mentor-java", "Đánh giá mentor Java", "70")
        ));
        return user;
    }

    private static SkillEvidence evidence(UUID userId, UUID skillId, EvidenceSource source,
                                          String sourceRef, String title, String score) {
        SkillEvidence item = new SkillEvidence();
        item.setUserId(userId);
        item.setSkillId(skillId);
        item.setSource(source);
        item.setSourceRef(sourceRef);
        item.setTitle(title);
        item.setScore(new BigDecimal(score));
        item.setWeight(BigDecimal.ONE);
        item.setRecordedAt(RECORDED_AT);
        item.setVerified(true);
        return item;
    }

    private static UpdateScoreWeightsRequest weightsRequest(int lms, int exam, int internship, int mentor,
                                                            String reason) {
        return new UpdateScoreWeightsRequest(List.of(
                new ScoreWeightItem("LMS", BigDecimal.valueOf(lms)),
                new ScoreWeightItem("EXAM", BigDecimal.valueOf(exam)),
                new ScoreWeightItem("INTERNSHIP", BigDecimal.valueOf(internship)),
                new ScoreWeightItem("MENTOR", BigDecimal.valueOf(mentor))
        ), reason);
    }

    private static SkillProfileView find(List<SkillProfileView> result, String code) {
        return result.stream().filter(v -> v.skill().code().equals(code)).findFirst().orElseThrow();
    }
}
