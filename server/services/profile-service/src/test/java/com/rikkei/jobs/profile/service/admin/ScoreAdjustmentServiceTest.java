package com.rikkei.jobs.profile.service.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.profile.dto.VerifiedSkillRecord;
import com.rikkei.jobs.profile.dto.admin.AdminDtos.ScoreAdjustmentView;
import com.rikkei.jobs.profile.dto.admin.AdminDtos.SetScoreAdjustmentRequest;
import com.rikkei.jobs.profile.entity.MappingSource;
import com.rikkei.jobs.profile.exception.FieldValidationException;
import com.rikkei.jobs.profile.service.SkillProfileService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/** DG-03 M2: dịch vụ điểm chỉnh tay trên H2 (chế độ PostgreSQL). */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:dg03_adjust;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "app.jwt.secret=test_secret_test_secret_test_secret_test_secret",
        "app.sync.nightly-cron=-",
        "app.sync.on-open-enabled=false",
        "logging.level.root=WARN"
})
class ScoreAdjustmentServiceTest {
    static final UUID USER = UUID.fromString("30000000-0000-0000-0000-000000000001");
    static final UUID ADMIN = UUID.fromString("30000000-0000-0000-0000-000000000009");
    static final Instant RECORDED = Instant.parse("2026-10-20T01:00:00Z");

    @Autowired ScoreAdjustmentService service;
    @Autowired SkillProfileService skillProfile;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void reset() {
        for (String table : List.of("change_logs", "score_adjustments", "manual_overrides", "skill_evidences",
                "skill_scores", "external_records", "skill_profile_states", "candidate_profiles")) {
            jdbc.update("DELETE FROM profile." + table);
        }
        jdbc.update("UPDATE profile.score_weights SET weight = CASE source WHEN 'LMS' THEN 30 WHEN 'EXAM' THEN 20 "
                + "WHEN 'INTERNSHIP' THEN 25 ELSE 25 END");
        jdbc.execute("CREATE TABLE IF NOT EXISTS public.users (id UUID PRIMARY KEY, email VARCHAR(255) NOT NULL, "
                + "full_name VARCHAR(255) NOT NULL, role VARCHAR(20) NOT NULL, lms_user_id VARCHAR(100) UNIQUE, "
                + "status VARCHAR(10) NOT NULL DEFAULT 'ACTIVE')");
        jdbc.update("DELETE FROM public.users");
        jdbc.update("INSERT INTO public.users (id, email, full_name, role, lms_user_id) VALUES (?, ?, ?, 'CANDIDATE', ?)",
                USER, "dg03@rikkeijobs.test", "Trần Thị Bình", "lms-dg03");
        jdbc.update("INSERT INTO profile.candidate_profiles (user_id, full_name, email, program, class_code, "
                        + "course_name, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
                USER, "Trần Thị Bình", "dg03@rikkeijobs.test", "Java Backend", "JB-09", "Khoá 09",
                java.sql.Timestamp.from(RECORDED));
    }

    @Test
    void setStoresAdjustmentAndRecomputes() {
        UUID java = javaEvidence();
        ScoreAdjustmentView view = service.set(USER, java, req("60", "Phúc khảo"), ADMIN);
        assertThat(view.oldScore()).isEqualByComparingTo("83");
        assertThat(view.newScore()).isEqualByComparingTo("60");
        assertThat(view.removedAt()).isNull();
        assertThat(verified(java)).isEqualByComparingTo("60");
    }

    @Test
    void setTwiceKeepsExactlyOneActiveRow() {
        UUID java = javaEvidence();
        service.set(USER, java, req("60", "Lần 1"), ADMIN);
        ScoreAdjustmentView second = service.set(USER, java, req("70", "Lần 2"), ADMIN);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM profile.score_adjustments WHERE removed_at IS NULL",
                Integer.class)).isEqualTo(1);
        assertThat(second.oldScore()).isEqualByComparingTo("60");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM profile.score_adjustments WHERE new_score = 60 "
                + "AND removed_at IS NOT NULL", Integer.class)).isEqualTo(1);
        assertThat(verified(java)).isEqualByComparingTo("70");
    }

    @Test
    void blankReasonRejected() {
        UUID java = javaEvidence();
        assertThatThrownBy(() -> service.set(USER, java, req("60", "  "), ADMIN))
                .isInstanceOfSatisfying(FieldValidationException.class,
                        e -> assertThat(e.getField()).isEqualTo("reason"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM profile.score_adjustments", Integer.class)).isZero();
        assertThat(verified(java)).isEqualByComparingTo("83");
    }

    @Test
    void scoreRoundedToSixDecimals() {
        UUID java = javaEvidence();
        ScoreAdjustmentView view = service.set(USER, java, req("59.9999995", "Làm tròn"), ADMIN);
        assertThat(view.newScore()).isEqualByComparingTo("60.000000");
        assertThat(view.newScore().scale()).isEqualTo(6);
        assertThatThrownBy(() -> service.set(USER, java, req("100.000001", "Quá"), ADMIN))
                .isInstanceOf(FieldValidationException.class);
        service.set(USER, java, req("100", "Biên trên"), ADMIN);
        service.set(USER, java, req("0", "Biên dưới"), ADMIN);
    }

    @Test
    void unknownUserOrSkillIs404() {
        UUID java = javaEvidence();
        assertThatThrownBy(() -> service.set(UUID.randomUUID(), java, req("60", "x"), ADMIN))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.set(USER, UUID.randomUUID(), req("60", "x"), ADMIN))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void removeRestoresComputedScore() {
        UUID java = javaEvidence();
        service.set(USER, java, req("60", "Phúc khảo"), ADMIN);
        ScoreAdjustmentView closed = service.remove(USER, java, ADMIN);
        assertThat(closed.removedAt()).isNotNull();
        assertThat(closed.newScore()).isEqualByComparingTo("60");
        assertThat(verified(java)).isEqualByComparingTo("83");
    }

    @Test
    void removeAndSupersedeRecordRemovedBy() {
        UUID java = javaEvidence();
        UUID admin2 = UUID.fromString("30000000-0000-0000-0000-00000000000a");
        service.set(USER, java, req("60", "Lần 1"), ADMIN);
        // Admin khác thay thế: dòng cũ phải ghi admin thực hiện việc đóng.
        service.set(USER, java, req("70", "Lần 2"), admin2);
        assertThat(jdbc.queryForObject("SELECT removed_by FROM profile.score_adjustments WHERE new_score = 60",
                UUID.class)).isEqualTo(admin2);
        // Gỡ hẳn dòng đang hiệu lực: phải ghi admin gỡ.
        ScoreAdjustmentView closed = service.remove(USER, java, ADMIN);
        assertThat(closed.removedBy()).isEqualTo(ADMIN);
        assertThat(jdbc.queryForObject("SELECT removed_by FROM profile.score_adjustments WHERE new_score = 70",
                UUID.class)).isEqualTo(ADMIN);
    }

    @Test
    void removeWithoutActiveIs404() {
        UUID java = javaEvidence();
        assertThatThrownBy(() -> service.remove(USER, java, ADMIN)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void removeLastSourceDropsRow() {
        UUID git = skillId("GIT");
        service.set(USER, git, req("75", "Chỉ có điểm chỉnh tay"), ADMIN);
        assertThat(verified(git)).isEqualByComparingTo("75");
        service.remove(USER, git, ADMIN);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM profile.skill_scores WHERE user_id = ? AND skill_id = ?",
                Integer.class, USER, git)).isZero();
    }

    @Test
    void changeLogsWritten() {
        UUID java = javaEvidence();
        service.set(USER, java, req("60", "Phúc khảo"), ADMIN);
        List<Map<String, Object>> logs = jdbc.queryForList(
                "SELECT * FROM profile.change_logs WHERE entity = 'SCORE_ADJUSTMENT'");
        assertThat(logs).hasSize(1);
        Map<String, Object> log = logs.get(0);
        assertThat(log.get("entity_id")).isEqualTo(USER.toString());
        assertThat(log.get("field")).isEqualTo("score:JAVA");
        assertThat(log.get("old_value").toString()).startsWith("83");
        assertThat(log.get("new_value").toString()).startsWith("60");
        assertThat(log.get("reason")).isEqualTo("Phúc khảo");
        assertThat(log.get("admin_id").toString()).isEqualTo(ADMIN.toString());

        service.remove(USER, java, ADMIN);
        List<Map<String, Object>> after = jdbc.queryForList(
                "SELECT * FROM profile.change_logs WHERE entity = 'SCORE_ADJUSTMENT' AND reason IS NULL");
        assertThat(after).hasSize(1);
        assertThat(after.get(0).get("old_value").toString()).startsWith("60");
        assertThat(after.get(0).get("new_value").toString()).startsWith("83");
    }

    @Test
    void historyUnknownUserOrSkillIs404() {
        UUID java = javaEvidence();
        assertThatThrownBy(() -> service.history(UUID.randomUUID(), java))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.history(USER, UUID.randomUUID()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void historyNewestFirst() {
        UUID java = javaEvidence();
        service.set(USER, java, req("60", "Lần 1"), ADMIN);
        service.set(USER, java, req("70", "Lần 2"), ADMIN);
        List<ScoreAdjustmentView> history = service.history(USER, java);
        assertThat(history).hasSize(2);
        assertThat(history.get(0).newScore()).isEqualByComparingTo("70");
        assertThat(history.get(1).newScore()).isEqualByComparingTo("60");
    }

    // ---------- helpers ----------

    private static SetScoreAdjustmentRequest req(String score, String reason) {
        return new SetScoreAdjustmentRequest(new BigDecimal(score), reason);
    }

    /** JAVA có bằng chứng LMS 85 (trọng số 30) và EXAM 80 (trọng số 20) → 83. */
    private UUID javaEvidence() {
        skillProfile.importVerifiedRecords(USER, List.of(
                new VerifiedSkillRecord(MappingSource.LMS, "JAVA01", "dg03-lms", "Java LMS",
                        BigDecimal.valueOf(85), RECORDED),
                new VerifiedSkillRecord(MappingSource.EXAM, "JAVA01", "dg03-exam", "Java thi",
                        BigDecimal.valueOf(80), RECORDED)));
        UUID java = skillId("JAVA");
        assertThat(verified(java)).isEqualByComparingTo("83");
        return java;
    }

    private UUID skillId(String code) {
        return jdbc.queryForObject("SELECT id FROM profile.skills WHERE code = ?", UUID.class, code);
    }

    private BigDecimal verified(UUID skillId) {
        return jdbc.queryForObject("SELECT verified_score FROM profile.skill_scores WHERE user_id = ? AND skill_id = ?",
                BigDecimal.class, USER, skillId);
    }
}
