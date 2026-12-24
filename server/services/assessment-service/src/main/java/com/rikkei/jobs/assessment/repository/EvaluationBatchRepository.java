package com.rikkei.jobs.assessment.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class EvaluationBatchRepository {
    private final JdbcTemplate jdbc;

    public EvaluationBatchRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Batch(UUID id, UUID templateId, String pmCode) {}

    /** Mọi ánh xạ đợt; bảng chỉ có một dòng cho mỗi đợt thực tập. */
    public List<Batch> findAll() {
        return jdbc.query("SELECT evaluation_batch_id, template_id, pm_batch_id FROM assessment.internship_batch_links",
                (rs, row) -> new Batch(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3)));
    }

    /** Tạo ánh xạ cho đợt chưa có (chưa gắn mẫu phiếu) rồi trả ánh xạ hiện hành. */
    public Batch ensure(String pmCode) {
        jdbc.update("""
                INSERT INTO assessment.internship_batch_links (evaluation_batch_id, pm_batch_id) VALUES (?, ?)
                ON CONFLICT DO NOTHING
                """, UUID.randomUUID(), pmCode);
        return lockForPmCode(pmCode).orElseThrow();
    }

    public Optional<Batch> lockForPmCode(String pmCode) {
        return jdbc.query("""
                SELECT evaluation_batch_id, template_id, pm_batch_id FROM assessment.internship_batch_links
                WHERE pm_batch_id = ? FOR UPDATE
                """, (rs, row) -> new Batch(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3)),
                pmCode).stream().findFirst();
    }

    public Optional<Batch> lockForId(UUID id) {
        return findById(id, " FOR UPDATE");
    }

    public Optional<Batch> findById(UUID id) {
        return findById(id, "");
    }

    private Optional<Batch> findById(UUID id, String lockClause) {
        return jdbc.query("""
                SELECT evaluation_batch_id, template_id, pm_batch_id FROM assessment.internship_batch_links
                WHERE evaluation_batch_id = ?
                """ + lockClause, (rs, row) -> new Batch(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3)),
                id).stream().findFirst();
    }
}
