package com.rikkei.jobs.assessment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;

class EvaluationUpgradeTest {
    private static final UUID TEMPLATE = UUID.fromString("a1000000-0000-0000-0000-000000000001");
    private static final UUID CRITERION = UUID.fromString("b1000000-0000-0000-0000-000000000001");

    @Test
    void upgradesV6WithDuplicateDraftsAndSubmissionsWithoutLosingTheirScores() {
        try (var postgres = new PostgreSQLContainer<>("postgres:16-alpine")) {
            postgres.start();
            var dataSource = new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(),
                    postgres.getPassword());
            Flyway.configure().dataSource(dataSource).schemas("assessment").target("6").load().migrate();
            var db = new JdbcTemplate(dataSource);
            UUID user = UUID.randomUUID();
            UUID mentor = UUID.randomUUID();
            UUID batch = UUID.randomUUID();
            UUID otherBatch = UUID.randomUUID();
            UUID draft = legacyEvaluation(db, user, mentor, batch, "DRAFT", 91);
            UUID earlier = legacyEvaluation(db, user, mentor, batch, "SUBMITTED", 82);
            UUID canonical = legacyEvaluation(db, user, mentor, batch, "SUBMITTED", 93);
            db.update("UPDATE assessment.evaluations SET submitted_at = CURRENT_TIMESTAMP - INTERVAL '1 day' WHERE id = ?",
                    earlier);
            UUID independent = legacyEvaluation(db, user, mentor, otherBatch, "DRAFT", 75);

            var latest = Flyway.configure().dataSource(dataSource).schemas("assessment").load();
            latest.migrate();
            latest.validate();
            assertThat(latest.migrate().migrationsExecuted).isZero();

            assertThat(db.queryForList("SELECT id FROM assessment.evaluations WHERE internship_batch_key = ?",
                    UUID.class, batch)).containsExactly(canonical);
            assertThat(db.queryForList("SELECT id FROM assessment.evaluations WHERE internship_batch_key = ?",
                    UUID.class, otherBatch)).containsExactly(independent);
            assertThat(db.queryForList("""
                    SELECT evaluation_id FROM assessment.legacy_internship_evaluation_duplicates
                    WHERE original_batch_id = ? AND canonical_evaluation_id = ?
                    """, UUID.class, batch, canonical)).containsExactlyInAnyOrder(draft, earlier);
            assertThat(db.queryForList("SELECT score FROM assessment.evaluation_scores", Integer.class))
                    .containsExactlyInAnyOrder(91, 82, 93, 75);
            assertThat(db.queryForObject("SELECT overall_comment FROM assessment.evaluations WHERE id = ?",
                    String.class, draft)).isEqualTo("Historical comment 91");

            assertThatThrownBy(() -> db.update("""
                    INSERT INTO assessment.evaluations (id, template_id, user_id, mentor_id, context,
                        batch_id, internship_batch_key, created_at, updated_at)
                    VALUES (?, ?, ?, ?, 'INTERNSHIP', ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                    """, UUID.randomUUID(), TEMPLATE, user, mentor, batch, batch))
                    .isInstanceOf(DuplicateKeyException.class);
        }
    }

    private UUID legacyEvaluation(JdbcTemplate db, UUID user, UUID mentor, UUID batch, String status, int score) {
        UUID id = UUID.randomUUID();
        db.update("""
                INSERT INTO assessment.evaluations (id, template_id, user_id, mentor_id, context,
                    batch_id, status, overall_comment, submitted_at, created_at, updated_at)
                VALUES (?, ?, ?, ?, 'INTERNSHIP', ?, ?, ?,
                    CASE WHEN ? = 'SUBMITTED' THEN CURRENT_TIMESTAMP ELSE NULL END,
                    CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, id, TEMPLATE, user, mentor, batch, status, "Historical comment " + score, status);
        db.update("INSERT INTO assessment.evaluation_scores (evaluation_id, criterion_id, score) VALUES (?, ?, ?)",
                id, CRITERION, score);
        return id;
    }
}
