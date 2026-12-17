package com.rikkei.jobs.profile.service.admin;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.rikkei.jobs.profile.config.SyncProperties;
import com.rikkei.jobs.profile.dto.SelfSkillRequest;
import com.rikkei.jobs.profile.dto.SkillProfileView;
import com.rikkei.jobs.profile.dto.VerifiedSkillRecord;
import com.rikkei.jobs.profile.dto.admin.AdminDtos.ScoreWeightItem;
import com.rikkei.jobs.profile.dto.admin.AdminDtos.ScoreWeightsView;
import com.rikkei.jobs.profile.dto.admin.AdminDtos.UpdateScoreWeightsRequest;
import com.rikkei.jobs.profile.entity.MappingSource;
import com.rikkei.jobs.profile.entity.Skill;
import com.rikkei.jobs.profile.exception.FieldValidationException;
import com.rikkei.jobs.profile.repository.admin.ScoreWeightRepository;
import com.rikkei.jobs.profile.repository.SkillRepository;
import com.rikkei.jobs.profile.repository.SkillScoreRepository;
import com.rikkei.jobs.profile.service.CompositeScoreCalculator;
import com.rikkei.jobs.profile.service.SkillProfileService;
import com.rikkei.jobs.profile.service.SkillScoreCalculator;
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
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

/** DG-03: lưu trọng số xong (commit) mới tính lại điểm mọi ứng viên; mỗi ứng viên một giao dịch riêng. */
@DataJpaTest(showSql = false, properties = {
        "spring.datasource.url=jdbc:h2:mem:dg03apply;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.sql.init.mode=never",
        "spring.jpa.show-sql=false",
        "debug=false",
        "logging.level.root=WARN",
        "logging.level.org.hibernate.SQL=WARN",
        "logging.level.org.hibernate.engine.jdbc.spi.SqlExceptionHelper=OFF"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ScoreWeightApplyService.class, ScoreWeightService.class, ChangeLogService.class, SkillProfileService.class, com.rikkei.jobs.profile.service.badge.BadgeService.class, com.rikkei.jobs.profile.service.badge.BadgeRuleParser.class, com.rikkei.jobs.profile.mapper.BadgeMapper.class,
        SkillScoreCalculator.class, CompositeScoreCalculator.class, com.rikkei.jobs.profile.mapper.ScoreAdjustmentMapper.class, ScoreWeightApplyServiceTest.FixedClockConfiguration.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ScoreWeightApplyServiceTest {
    private static final Instant RECORDED_AT = Instant.parse("2026-10-20T08:00:00Z");
    private static final UUID ADMIN = UUID.randomUUID();

    @Autowired ScoreWeightApplyService applyService;
    @Autowired ScoreWeightService weightService;
    @Autowired ScoreWeightRepository weightRepository;
    @Autowired SkillRepository skills;
    @Autowired SkillScoreRepository scores;
    @SpyBean SkillProfileService profiles;

    @TestConfiguration
    @EnableConfigurationProperties(SyncProperties.class)
    static class FixedClockConfiguration {
        @Bean
        Clock skillProfileClock() {
            return Clock.fixed(Instant.parse("2026-11-11T00:00:00Z"), ZoneOffset.UTC);
        }
    }

    /** Đưa trọng số về mặc định 30/20/25/25 để các test không ảnh hưởng nhau. */
    @AfterEach
    void restoreDefaultWeights() {
        reset(profiles);
        weightService.update(request(30, 20, 25, 25), ADMIN);
    }

    @Test
    void recomputesAllUsersAfterWeightsCommit() {
        UUID first = userWithLmsAndExam();
        UUID second = userWithLmsAndExam();
        assertThat(java(first).verifiedScore()).isEqualByComparingTo("83");
        assertThat(java(second).verifiedScore()).isEqualByComparingTo("83");

        applyService.updateAndRecompute(request(20, 40, 20, 20), ADMIN);

        // (85 × 20 + 80 × 40) / (20 + 40) = 81.666667.
        assertThat(java(first).verifiedScore()).isEqualByComparingTo("81.666667");
        assertThat(java(second).verifiedScore()).isEqualByComparingTo("81.666667");
    }

    @Test
    void weightsAreVisibleToRecompute() {
        UUID user = userWithLmsAndExam();

        ScoreWeightsView returned = applyService.updateAndRecompute(request(20, 40, 20, 20), ADMIN);

        // Trọng số đã commit: đọc bằng giao dịch mới thấy giá trị mới, và điểm tính lại theo giá trị mới.
        assertThat(weightService.get().weights()).extracting(ScoreWeightItem::source, i -> i.weight().intValue())
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("LMS", 20), org.assertj.core.groups.Tuple.tuple("EXAM", 40),
                        org.assertj.core.groups.Tuple.tuple("INTERNSHIP", 20), org.assertj.core.groups.Tuple.tuple("MENTOR", 20));
        assertThat(returned.weights()).extracting(ScoreWeightItem::source)
                .containsExactly("LMS", "EXAM", "INTERNSHIP", "MENTOR");
        assertThat(java(user).verifiedScore()).isEqualByComparingTo("81.666667");
    }

    @Test
    void oneBrokenUserDoesNotStopOthers() {
        UUID broken = userWithLmsAndExam();
        UUID healthy = userWithLmsAndExam();
        doThrow(new IllegalStateException("Lỗi giả lập")).when(profiles).recomputeScores(broken);

        org.assertj.core.api.Assertions.assertThatCode(() -> applyService.updateAndRecompute(request(20, 40, 20, 20), ADMIN))
                .doesNotThrowAnyException();

        assertThat(java(healthy).verifiedScore()).isEqualByComparingTo("81.666667");
        assertThat(java(broken).verifiedScore()).isEqualByComparingTo("83");
    }

    @Test
    void failedRecomputesAreLoggedAtErrorWithCount() {
        UUID broken = userWithLmsAndExam();
        userWithLmsAndExam();
        doThrow(new IllegalStateException("Lỗi giả lập")).when(profiles).recomputeScores(broken);

        ch.qos.logback.classic.Logger logger =
                (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory.getLogger(ScoreWeightApplyService.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            applyService.updateAndRecompute(request(20, 40, 20, 20), ADMIN);
        } finally {
            logger.detachAppender(appender);
        }

        assertThat(appender.list).anySatisfy(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.ERROR);
            assertThat(event.getFormattedMessage()).contains("1").contains("thất bại");
        });
    }

    @Test
    void selfScoreOnlySkillSurvivesRecomputeAll() {
        UUID user = UUID.randomUUID();
        Skill git = skills.findByCode("GIT").orElseThrow();
        profiles.replaceSelfSkills(user, List.of(new SelfSkillRequest(git.getId(), new BigDecimal("75"))));

        applyService.updateAndRecompute(request(20, 40, 20, 20), ADMIN);

        var score = scores.findAllByIdUserId(user).stream()
                .filter(s -> s.getId().getSkillId().equals(git.getId())).findFirst().orElseThrow();
        assertThat(score.getVerifiedScore()).isNull();
        assertThat(score.getSelfScore()).isEqualByComparingTo("75");
    }

    @Test
    void invalidWeightsNotRecomputed() {
        UUID user = userWithLmsAndExam();

        assertThatThrownBy(() -> applyService.updateAndRecompute(request(30, 30, 30, 30), ADMIN))
                .isInstanceOf(FieldValidationException.class);

        assertThat(java(user).verifiedScore()).isEqualByComparingTo("83");
        assertThat(weightRepository.findAll()).extracting(w -> w.getWeight().intValue()).containsOnly(30, 20, 25);
    }

    private UUID userWithLmsAndExam() {
        UUID user = UUID.randomUUID();
        profiles.importVerifiedRecords(user, List.of(
                new VerifiedSkillRecord(MappingSource.LMS, "JAVA01", "java-" + user, "Kết quả JAVA01",
                        new BigDecimal("85"), RECORDED_AT),
                new VerifiedSkillRecord(MappingSource.EXAM, "JAVA01", "exam-" + user, "Thi Java",
                        new BigDecimal("80"), RECORDED_AT)));
        return user;
    }

    private SkillProfileView java(UUID user) {
        return profiles.getSkills(user).stream().filter(v -> v.skill().code().equals("JAVA")).findFirst().orElseThrow();
    }

    private static UpdateScoreWeightsRequest request(int lms, int exam, int internship, int mentor) {
        return new UpdateScoreWeightsRequest(List.of(
                new ScoreWeightItem("LMS", BigDecimal.valueOf(lms)),
                new ScoreWeightItem("EXAM", BigDecimal.valueOf(exam)),
                new ScoreWeightItem("INTERNSHIP", BigDecimal.valueOf(internship)),
                new ScoreWeightItem("MENTOR", BigDecimal.valueOf(mentor))), "test");
    }
}
