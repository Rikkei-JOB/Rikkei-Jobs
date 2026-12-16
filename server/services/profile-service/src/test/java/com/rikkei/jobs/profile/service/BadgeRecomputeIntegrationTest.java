package com.rikkei.jobs.profile.service;

import com.rikkei.jobs.profile.dto.MentorSkillRecord;
import com.rikkei.jobs.profile.dto.VerifiedSkillRecord;
import com.rikkei.jobs.profile.dto.admin.AdminDtos.ScoreWeightItem;
import com.rikkei.jobs.profile.dto.admin.AdminDtos.SetScoreAdjustmentRequest;
import com.rikkei.jobs.profile.dto.admin.AdminDtos.UpdateScoreWeightsRequest;
import com.rikkei.jobs.profile.entity.MappingSource;
import com.rikkei.jobs.profile.entity.UserBadge;
import com.rikkei.jobs.profile.repository.UserBadgeRepository;
import com.rikkei.jobs.profile.service.admin.ScoreAdjustmentService;
import com.rikkei.jobs.profile.service.admin.ScoreWeightApplyService;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/** DG-03 M3: mỗi lần tính lại điểm kỹ năng đều xét lại huy hiệu (cấp, thu hồi, cấp lại) trong cùng giao dịch. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:dg03_badge_recompute;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "app.jwt.secret=test_secret_test_secret_test_secret_test_secret",
        "app.sync.nightly-cron=-",
        "app.sync.on-open-enabled=false",
        "logging.level.root=WARN"
})
class BadgeRecomputeIntegrationTest {
    static final UUID USER = UUID.fromString("30000000-0000-0000-0000-0000000000b1");
    static final UUID ADMIN = UUID.fromString("30000000-0000-0000-0000-0000000000b9");
    static final Instant RECORDED = Instant.now().minus(1, ChronoUnit.DAYS).truncatedTo(ChronoUnit.MICROS);
    static final UUID JAVA_BADGE = UUID.fromString("00000000-0000-0000-0002-000000000001");
    static final UUID IOC_BADGE = UUID.fromString("00000000-0000-0000-0002-000000000002");

    @Autowired SkillProfileService profiles;
    @Autowired ScoreWeightApplyService applyService;
    @Autowired ScoreAdjustmentService adjustmentService;
    @Autowired UserBadgeRepository userBadges;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void reset() {
        clean();
        jdbc.execute("CREATE TABLE IF NOT EXISTS public.users (id UUID PRIMARY KEY, email VARCHAR(255) NOT NULL, "
                + "full_name VARCHAR(255) NOT NULL, role VARCHAR(20) NOT NULL, lms_user_id VARCHAR(100) UNIQUE, "
                + "status VARCHAR(10) NOT NULL DEFAULT 'ACTIVE')");
        jdbc.update("DELETE FROM public.users");
        jdbc.update("INSERT INTO public.users (id, email, full_name, role, lms_user_id) VALUES (?, ?, ?, 'CANDIDATE', ?)",
                USER, "dg03badge@rikkeijobs.test", "Lê Văn Cường", "lms-dg03-badge");
        jdbc.update("INSERT INTO profile.candidate_profiles (user_id, full_name, email, program, class_code, "
                        + "course_name, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
                USER, "Lê Văn Cường", "dg03badge@rikkeijobs.test", "Java Backend", "JB-09", "Khoá 09",
                Timestamp.from(RECORDED));
    }

    /** Trả trọng số về mặc định để các lớp test khác dùng chung DB không bị ảnh hưởng. */
    @AfterEach
    void restore() {
        clean();
    }

    private void clean() {
        for (String table : List.of("user_badges", "internships", "change_logs", "score_adjustments",
                "manual_overrides", "skill_evidences", "skill_scores", "external_records",
                "skill_profile_states", "candidate_profiles")) {
            jdbc.update("DELETE FROM profile." + table);
        }
        jdbc.update("UPDATE profile.score_weights SET weight = CASE source WHEN 'LMS' THEN 30 WHEN 'EXAM' THEN 20 "
                + "WHEN 'INTERNSHIP' THEN 25 ELSE 25 END");
    }

    @Test
    void recomputeGrantsJavaBadge() {
        profiles.importVerifiedRecords(USER, List.of(
                verified(MappingSource.LMS, "dg03-b-lms", "90"),
                verified(MappingSource.EXAM, "dg03-b-exam", "90")));

        assertThat(activeBadgeIds()).containsExactly(JAVA_BADGE);
    }

    @Test
    void weightChangeRevokesBadge() {
        grantViaLmsAndMentor();
        assertThat(activeBadgeIds()).containsExactly(JAVA_BADGE);

        // (100×10 + 70×45)/55 = 75.454545 < 85 nên huy hiệu bị thu hồi, dòng cũ vẫn còn.
        applyService.updateAndRecompute(weights(10, 20, 25, 45), ADMIN);

        assertThat(activeBadgeIds()).isEmpty();
        List<UserBadge> all = userBadges.findAllByUserId(USER);
        assertThat(all).hasSize(1);
        assertThat(all.get(0).getRevokedAt()).isNotNull();
    }

    @Test
    void manualAdjustmentLowersAndRevokes() {
        grantViaLmsAndMentor();
        assertThat(activeBadgeIds()).containsExactly(JAVA_BADGE);
        UUID java = jdbc.queryForObject("SELECT id FROM profile.skills WHERE code = 'JAVA'", UUID.class);

        adjustmentService.set(USER, java, new SetScoreAdjustmentRequest(new BigDecimal("60"), "Phúc khảo"), ADMIN);
        assertThat(activeBadgeIds()).isEmpty();

        adjustmentService.remove(USER, java, ADMIN);
        assertThat(activeBadgeIds()).containsExactly(JAVA_BADGE);
        assertThat(userBadges.findAllByUserId(USER)).hasSize(2);
    }

    @Test
    void internshipFinalScoreGrantsIocOnRecompute() {
        UUID internship = UUID.randomUUID();
        jdbc.update("INSERT INTO profile.internships (id, user_id, batch_id, final_score, synced_at) "
                + "VALUES (?, ?, ?, ?, ?)", internship, USER, "IOC-JB-2026-09", new BigDecimal("8"),
                Timestamp.from(RECORDED));
        profiles.recomputeSkills(USER);
        assertThat(activeBadgeIds()).containsExactly(IOC_BADGE);

        jdbc.update("UPDATE profile.internships SET final_score = ? WHERE id = ?", new BigDecimal("5"), internship);
        profiles.recomputeSkills(USER);
        assertThat(activeBadgeIds()).isEmpty();
        assertThat(userBadges.findAllByUserId(USER)).hasSize(1);
    }

    // ---------- helpers ----------

    /** JAVA: LMS 100 và MENTOR 70 với trọng số mặc định → (100×30 + 70×25)/55 = 86.363636 (đủ 2 nguồn, ≥ 85). */
    private void grantViaLmsAndMentor() {
        profiles.importVerifiedRecords(USER, List.of(verified(MappingSource.LMS, "dg03-b-lms", "100")));
        profiles.importMentorEvidence(USER, "dg03-b-eval", List.of(new MentorSkillRecord("JAVA",
                new BigDecimal("70"), BigDecimal.ONE, "Đánh giá mentor Java", RECORDED, "dg03-b-eval:java")));
    }

    private static VerifiedSkillRecord verified(MappingSource source, String ref, String score) {
        return new VerifiedSkillRecord(source, "JAVA01", ref, "Java " + source, new BigDecimal(score), RECORDED);
    }

    private static UpdateScoreWeightsRequest weights(int lms, int exam, int internship, int mentor) {
        return new UpdateScoreWeightsRequest(List.of(
                new ScoreWeightItem("LMS", BigDecimal.valueOf(lms)),
                new ScoreWeightItem("EXAM", BigDecimal.valueOf(exam)),
                new ScoreWeightItem("INTERNSHIP", BigDecimal.valueOf(internship)),
                new ScoreWeightItem("MENTOR", BigDecimal.valueOf(mentor))), "Đổi trọng số để kiểm thử huy hiệu DG-03");
    }

    private List<UUID> activeBadgeIds() {
        return userBadges.findAllByUserIdAndRevokedAtIsNull(USER).stream().map(UserBadge::getBadgeId).toList();
    }
}
