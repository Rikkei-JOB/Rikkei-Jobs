package com.rikkei.jobs.assessment.repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Các việc đánh giá thực tập mentor đã hủy (DG-04). */
@Repository
public class EvaluationCancellationRepository {
    private final JdbcTemplate jdbc;

    public EvaluationCancellationRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Cancellation(UUID userId, UUID batchId, String reason, Instant cancelledAt) {}

    public List<Cancellation> findByMentorId(UUID mentorId) {
        return jdbc.query("""
                SELECT user_id, batch_id, reason, cancelled_at FROM assessment.evaluation_task_cancellations
                WHERE mentor_id = ?
                """, (rs, row) -> new Cancellation(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                rs.getString(3), rs.getObject(4, OffsetDateTime.class).toInstant()), mentorId);
    }

    public boolean exists(UUID userId, UUID batchId, UUID mentorId) {
        Integer rows = jdbc.queryForObject("""
                SELECT count(*) FROM assessment.evaluation_task_cancellations
                WHERE mentor_id = ? AND user_id = ? AND batch_id = ?
                """, Integer.class, mentorId, userId, batchId);
        return rows != null && rows > 0;
    }

    /** @param evaluationId phiếu nháp bị hủy; null khi hủy việc chưa có phiếu */
    public void insert(UUID userId, UUID batchId, UUID mentorId, UUID evaluationId, String reason, Instant now) {
        jdbc.update("""
                INSERT INTO assessment.evaluation_task_cancellations
                    (id, user_id, batch_id, mentor_id, evaluation_id, reason, cancelled_at, cancelled_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), userId, batchId, mentorId, evaluationId, reason,
                now.atOffset(ZoneOffset.UTC), mentorId);
    }

    /** Gỡ tham chiếu tới phiếu nháp sắp xóa: link lms-pm mở lại sẽ tạo phiếu mới, lịch sử V6.1 vẫn còn. */
    public void detachEvaluation(UUID evaluationId) {
        jdbc.update("UPDATE assessment.evaluation_links SET evaluation_id = NULL WHERE evaluation_id = ?", evaluationId);
        jdbc.update("""
                UPDATE assessment.legacy_internship_evaluation_duplicates SET canonical_evaluation_id = NULL
                WHERE canonical_evaluation_id = ?
                """, evaluationId);
    }
}
