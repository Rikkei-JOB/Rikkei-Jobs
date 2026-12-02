package com.rikkei.jobs.recruitment.service;

import com.rikkei.jobs.recruitment.entity.ApplicationStatus;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository @RequiredArgsConstructor
public class JobBoardRepository {
    private final JdbcTemplate jdbc;
    public record Row(UUID applicationId, UUID userId, ApplicationStatus status, Instant appliedAt, Instant nextInterviewAt) {}

    // All application metadata is needed before name/score filters and per-column counts.
    // The aggregate is scoped to this JD; no cross-service joins or per-card detail reads.
    public List<Row> rows(UUID jobId, Instant now) {
        return jdbc.query("""
            select a.id, a.user_id, a.status, a.created_at, min(t.start_at) next_interview_at
            from recruitment.applications a
            left join recruitment.interview_rounds r on r.application_id=a.id
            left join recruitment.interview_schedules s on s.round_id=r.id and s.status='SCHEDULED'
            left join recruitment.interview_slots t on t.id=s.slot_id and t.start_at>?
            where a.job_id=?
            group by a.id, a.user_id, a.status, a.created_at
            order by a.created_at desc, a.id desc
            """, (rs,i)->new Row(rs.getObject("id",UUID.class), rs.getObject("user_id",UUID.class),
                ApplicationStatus.valueOf(rs.getString("status")), rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("next_interview_at")==null?null:rs.getTimestamp("next_interview_at").toInstant()),
            Timestamp.from(now), jobId);
    }
    public List<UUID> applicants(UUID jobId) {
        return jdbc.query("select distinct user_id from recruitment.applications where job_id=? order by user_id",
            (rs,i)->rs.getObject("user_id",UUID.class),jobId);
    }
}
