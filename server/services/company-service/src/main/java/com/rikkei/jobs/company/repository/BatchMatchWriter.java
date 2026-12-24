package com.rikkei.jobs.company.repository;

import com.rikkei.jobs.company.entity.MatchScore;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

/** JDBC batch, with the JD row held until commit to serialize against JD edits/invalidation. */
@Repository
public class BatchMatchWriter {
    private final JdbcTemplate jdbc;
    private final String schema;
    public BatchMatchWriter(JdbcTemplate jdbc, @Value("${spring.jpa.properties.hibernate.default_schema:company}") String schema) {
        if (!schema.matches("[a-zA-Z_][a-zA-Z0-9_]*")) throw new IllegalArgumentException("Invalid schema");
        this.jdbc = jdbc; this.schema = schema;
    }
    private Instant lastStarted;

    /** Keep start ordering at PostgreSQL timestamp precision, including equal/fixed clock ticks. */
    public synchronized Instant startedAt(Clock clock) {
        Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
        lastStarted = lastStarted == null || now.isAfter(lastStarted) ? now : lastStarted.plusNanos(1_000);
        return lastStarted;
    }

    @Transactional
    public void save(UUID jobId, Long expectedVersion, List<MatchScore> rows) {
        Long current = jdbc.execute((ConnectionCallback<Long>) connection -> {
            // H2 supports FOR UPDATE but not PostgreSQL's FOR SHARE.
            String lock = connection.getMetaData().getDatabaseProductName().equalsIgnoreCase("H2")
                ? " for update" : " for share";
            try (var statement = connection.prepareStatement("select version from " + schema + ".jobs where id=?" + lock)) {
                statement.setObject(1, jobId);
                try (var result = statement.executeQuery()) {
                    return result.next() ? result.getLong(1) : null;
                }
            }
        });
        if (!Objects.equals(current, expectedVersion)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "JD changed during matching; retry refresh");
        }
        if (Boolean.TRUE.equals(jdbc.execute((ConnectionCallback<Boolean>) connection ->
                connection.getMetaData().getDatabaseProductName().equalsIgnoreCase("H2")))) {
            for (MatchScore row : rows) {
                List<Timestamp> existing = jdbc.query("select computed_at from " + schema
                    + ".match_scores where job_id=? and user_id=?", (rs, n) -> rs.getTimestamp(1),
                    row.getJobId(), row.getUserId());
                if (existing.isEmpty()) {
                    jdbc.update("insert into " + schema
                        + ".match_scores(job_id,user_id,score,detail,stale,computed_at) values (?,?,?,?,?,?)",
                        row.getJobId(), row.getUserId(), row.getScore(), row.getDetail(), false,
                        Timestamp.from(row.getComputedAt()));
                } else if (existing.get(0).toInstant().isBefore(row.getComputedAt())) {
                    jdbc.update("update " + schema
                        + ".match_scores set score=?,detail=?,stale=false,computed_at=? where job_id=? and user_id=?",
                        row.getScore(), row.getDetail(), Timestamp.from(row.getComputedAt()),
                        row.getJobId(), row.getUserId());
                }
            }
            return;
        }
        jdbc.batchUpdate("insert into " + schema + ".match_scores(job_id,user_id,score,detail,stale,computed_at) "
            + "values (?,?,?,?,?,?) on conflict(job_id,user_id) do update set score=excluded.score, "
            + "detail=excluded.detail, stale=false, computed_at=excluded.computed_at "
            + "where " + schema + ".match_scores.computed_at < excluded.computed_at",
            rows.stream().sorted(Comparator.comparing(MatchScore::getUserId)).toList(), 100, (ps, row) -> {
                ps.setObject(1, row.getJobId()); ps.setObject(2, row.getUserId()); ps.setInt(3,row.getScore());
                ps.setString(4,row.getDetail()); ps.setBoolean(5,false); ps.setTimestamp(6,Timestamp.from(row.getComputedAt()));
            });
    }
}
