package com.rikkei.jobs.assessment.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class EvaluationLinkRepository {
    public record Link(UUID id, String mentorEmail, UUID userId, UUID batchId, UUID evaluationId,
                       Instant expiresAt, boolean revoked) {}

    private final JdbcTemplate jdbc;

    public EvaluationLinkRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Link> findByHash(String hash) {
        return jdbc.query("SELECT * FROM assessment.evaluation_links WHERE token_hash = ?", this::map, hash)
                .stream().findFirst();
    }

    public boolean isActive(UUID linkId, UUID evaluationId, Instant now) {
        Integer matches = jdbc.queryForObject("""
                SELECT count(*) FROM assessment.evaluation_links
                WHERE id = ? AND evaluation_id = ? AND revoked_at IS NULL AND expires_at > ?
                """, Integer.class, linkId, evaluationId, time(now));
        return matches != null && matches == 1;
    }

    public void replace(UUID id, String hash, String email, UUID userId, UUID batchId, Instant now, Instant expiresAt) {
        jdbc.update("""
                UPDATE assessment.evaluation_links SET revoked_at = ?, current_slot = NULL
                WHERE mentor_email = ? AND user_id = ? AND batch_id = ? AND current_slot = 1
                """, time(now), email, userId, batchId);
        jdbc.update("""
                INSERT INTO assessment.evaluation_links (id, token_hash, mentor_email, user_id, batch_id, expires_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """, id, hash, email, userId, batchId, time(expiresAt));
    }

    public void markUsed(UUID id, UUID evaluationId, Instant now) {
        jdbc.update("""
                UPDATE assessment.evaluation_links SET evaluation_id = ?, used_at = COALESCE(used_at, ?)
                WHERE id = ?
                """, evaluationId, time(now), id);
    }

    private Link map(ResultSet rs, int row) throws SQLException {
        return new Link(rs.getObject("id", UUID.class), rs.getString("mentor_email"),
                rs.getObject("user_id", UUID.class), rs.getObject("batch_id", UUID.class),
                rs.getObject("evaluation_id", UUID.class),
                rs.getObject("expires_at", OffsetDateTime.class).toInstant(), rs.getObject("revoked_at") != null);
    }

    private OffsetDateTime time(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
