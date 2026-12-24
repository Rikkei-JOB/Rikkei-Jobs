package com.rikkei.jobs.profile.migration;

import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Kiểm migration V24: bảng score_adjustments và ràng buộc change_logs mở thêm SCORE_ADJUSTMENT. */
class ScoreAdjustmentMigrationTest {

    private static JdbcTemplate jdbc;

    @BeforeAll
    static void migrate() {
        DataSource dataSource = new DriverManagerDataSource(
                "jdbc:h2:mem:v24-score-adjustments;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
                "sa", "");
        Flyway.configure()
                .dataSource(dataSource)
                .schemas("profile")
                .defaultSchema("profile")
                .locations("classpath:db/migration")
                .load()
                .migrate();
        jdbc = new JdbcTemplate(dataSource);
    }

    @Test
    void changeLogsAcceptsScoreAdjustmentEntity() {
        assertThat(insertChangeLog("SCORE_ADJUSTMENT")).isEqualTo(1);
    }

    @Test
    void changeLogsStillRejectsUnknownEntity() {
        assertThatThrownBy(() -> insertChangeLog("NOPE"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsScoreOutOfRange() {
        assertThatThrownBy(() -> insertAdjustment(null, "100.5", "lý do"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insertAdjustment(null, "-1", "lý do"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsBlankReason() {
        assertThatThrownBy(() -> insertAdjustment(null, "50", "   "))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void allowsNullOldScore() {
        assertThat(insertAdjustment(null, "50", "lý do")).isEqualTo(1);
    }

    private int insertChangeLog(String entity) {
        return jdbc.update(
                "insert into profile.change_logs (id, entity, entity_id, field, admin_id, created_at) "
                        + "values (?, ?, 'x', 'f', ?, current_timestamp)",
                UUID.randomUUID(), entity, UUID.randomUUID());
    }

    private int insertAdjustment(String oldScore, String newScore, String reason) {
        UUID skillId = jdbc.queryForObject("select id from profile.skills limit 1", UUID.class);
        return jdbc.update(
                "insert into profile.score_adjustments (id, user_id, skill_id, old_score, new_score, reason, admin_id, created_at) "
                        + "values (?, ?, ?, ?, ?, ?, ?, current_timestamp)",
                UUID.randomUUID(), UUID.randomUUID(), skillId,
                oldScore == null ? null : new java.math.BigDecimal(oldScore),
                new java.math.BigDecimal(newScore), reason, UUID.randomUUID());
    }
}
