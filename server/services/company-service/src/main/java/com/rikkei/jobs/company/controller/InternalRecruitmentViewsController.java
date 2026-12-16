package com.rikkei.jobs.company.controller;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/internal/jobs")
public class InternalRecruitmentViewsController {
    private final NamedParameterJdbcTemplate jdbc;

    private final String schema;

    public InternalRecruitmentViewsController(NamedParameterJdbcTemplate jdbc,
        @Value("${spring.flyway.default-schema}") String schema) {
        this.jdbc = jdbc;
        this.schema = '"' + schema.replace("\"", "\"\"") + '"';
    }

    public record Filter(Instant startInclusive, Instant endExclusive, UUID companyId, UUID jobId,
                         List<UUID> candidateIds) {}
    public record ViewRow(LocalDate day, UUID companyId, String companyName, UUID jobId, String jobTitle, long views) {}
    public record JobName(UUID companyId, String companyName, UUID jobId, String jobTitle) {}

    @PostMapping("/recruitment-views")
    public List<ViewRow> views(@RequestBody Filter filter) {
        if (filter.candidateIds() != null && filter.candidateIds().isEmpty()) return List.of();
        var parameters = new MapSqlParameterSource()
            .addValue("start", OffsetDateTime.ofInstant(filter.startInclusive(), ZoneOffset.UTC))
            .addValue("end", OffsetDateTime.ofInstant(filter.endExclusive(), ZoneOffset.UTC));
        var sql = new StringBuilder("""
            SELECT CAST(v.viewed_at AT TIME ZONE 'Asia/Ho_Chi_Minh' AS date) AS day,
                   j.company_id, c.name, j.id, j.title, COUNT(*) AS views
            FROM %1$s.job_views v
            JOIN %1$s.jobs j ON j.id = v.job_id
            JOIN %1$s.companies c ON c.id = j.company_id
            WHERE v.viewed_at >= :start AND v.viewed_at < :end
            """.formatted(schema));
        if (filter.companyId() != null) {
            sql.append(" AND j.company_id = :company");
            parameters.addValue("company", filter.companyId());
        }
        if (filter.jobId() != null) {
            sql.append(" AND j.id = :job");
            parameters.addValue("job", filter.jobId());
        }
        if (filter.candidateIds() != null) {
            sql.append(" AND v.user_id = ANY(CAST(:candidates AS uuid[]))");
            parameters.addValue("candidates", uuidArray(filter.candidateIds()));
        }
        sql.append(" GROUP BY 1, j.company_id, c.name, j.id, j.title");
        return jdbc.query(sql.toString(), parameters, (rs, row) -> new ViewRow(
            rs.getObject("day", LocalDate.class), rs.getObject("company_id", UUID.class), rs.getString("name"),
            rs.getObject("id", UUID.class), rs.getString("title"), rs.getLong("views")));
    }

    @PostMapping("/recruitment-job-names")
    public List<JobName> names(@RequestBody List<UUID> jobIds) {
        if (jobIds.isEmpty()) return List.of();
        return jdbc.query("""
            SELECT j.company_id, c.name, j.id, j.title FROM %1$s.jobs j
            JOIN %1$s.companies c ON c.id = j.company_id
            WHERE j.id = ANY(CAST(:jobs AS uuid[]))
            """.formatted(schema), new MapSqlParameterSource("jobs", uuidArray(jobIds)), (rs, row) ->
            new JobName(rs.getObject("company_id", UUID.class), rs.getString("name"),
                rs.getObject("id", UUID.class), rs.getString("title")));
    }

    private static String uuidArray(List<UUID> ids) {
        return "{" + String.join(",", ids.stream().map(UUID::toString).toList()) + "}";
    }
}

