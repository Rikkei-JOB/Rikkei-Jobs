package com.rikkei.jobs.recruitment.report;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import com.rikkei.jobs.recruitment.report.RecruitmentReportResponse.Counts;

@Repository
public class RecruitmentReportRepository {
    private static final String MILESTONES = """
        WITH active_ids AS (
            SELECT id FROM recruitment.applications WHERE created_at >= :start AND created_at < :end
            UNION
            SELECT application_id FROM recruitment.application_status_history
            WHERE created_at >= :start AND created_at < :end AND to_status IN ('INTERVIEW', 'OFFER', 'HIRED')
        ), scoped AS (
            SELECT a.id, a.created_at, a.job_id, a.job_title, a.company_id, a.company_name
            FROM active_ids ids JOIN recruitment.applications a ON a.id = ids.id
            WHERE a.created_at < :end
              AND (CAST(:company AS uuid) IS NULL OR a.company_id = CAST(:company AS uuid))
              AND (CAST(:job AS uuid) IS NULL OR a.job_id = CAST(:job AS uuid))
              AND (CAST(:candidates AS uuid[]) IS NULL OR a.user_id = ANY(CAST(:candidates AS uuid[])))
        ), milestones AS (
            SELECT a.*, h.interview, h.offer, h.hired
            FROM scoped a
            LEFT JOIN LATERAL (
                SELECT MIN(created_at) FILTER (WHERE to_status = 'INTERVIEW') AS interview,
                       MIN(created_at) FILTER (WHERE to_status = 'OFFER') AS offer,
                       MIN(created_at) FILTER (WHERE to_status = 'HIRED') AS hired
                FROM recruitment.application_status_history
                WHERE application_id = a.id AND created_at < :end
                  AND to_status IN ('INTERVIEW', 'OFFER', 'HIRED')
            ) h ON true
        )
        """;

    private final NamedParameterJdbcTemplate jdbc;

    public RecruitmentReportRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Activity(LocalDate day, UUID companyId, String companyName, UUID jobId, String jobTitle, Counts counts) {}
    public record PairCounts(long applied, long interviewed, long interviews, long offered, long offers, long hired) {}

    public record Aggregates(List<Activity> activity, PairCounts pairs) {}

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Aggregates aggregate(RecruitmentReportFilter filter) {
        return new Aggregates(countActivity(filter), countConversions(filter));
    }

    private List<Activity> countActivity(RecruitmentReportFilter filter) {
        return jdbc.query(MILESTONES + """
            , names AS (
                SELECT DISTINCT ON (job_id) job_id, job_title, company_name
                FROM scoped ORDER BY job_id, created_at DESC, id DESC
            ), activity AS (
                SELECT CAST(v.happened_at AT TIME ZONE 'Asia/Ho_Chi_Minh' AS date) AS day,
                       m.company_id, m.job_id,
                       COUNT(*) FILTER (WHERE v.step = 'APPLICATION') AS applications,
                       COUNT(*) FILTER (WHERE v.step = 'INTERVIEW') AS interviews,
                       COUNT(*) FILTER (WHERE v.step = 'OFFER') AS offers,
                       COUNT(*) FILTER (WHERE v.step = 'HIRED') AS hires
                FROM milestones m
                CROSS JOIN LATERAL (VALUES ('APPLICATION', m.created_at), ('INTERVIEW', m.interview),
                                           ('OFFER', m.offer), ('HIRED', m.hired)) v(step, happened_at)
                WHERE v.happened_at >= :start AND v.happened_at < :end
                GROUP BY 1, m.company_id, m.job_id
            )
            SELECT activity.*, names.company_name, names.job_title
            FROM activity JOIN names USING (job_id)
            """, parameters(filter), (rs, row) -> new Activity(
                rs.getObject("day", LocalDate.class), rs.getObject("company_id", UUID.class),
                rs.getString("company_name"), rs.getObject("job_id", UUID.class), rs.getString("job_title"),
                new Counts(0, rs.getLong("applications"), rs.getLong("interviews"), rs.getLong("offers"), rs.getLong("hires"))));
    }

    private PairCounts countConversions(RecruitmentReportFilter filter) {
        return jdbc.queryForObject(MILESTONES + """
            SELECT COUNT(*) FILTER (WHERE created_at >= :start) AS applied,
                   COUNT(*) FILTER (WHERE created_at >= :start AND interview >= created_at) AS interviewed,
                   COUNT(*) FILTER (WHERE interview >= :start) AS interviews,
                   COUNT(*) FILTER (WHERE interview >= :start AND offer >= interview) AS offered,
                   COUNT(*) FILTER (WHERE offer >= :start) AS offers,
                   COUNT(*) FILTER (WHERE offer >= :start AND hired >= offer) AS hired
            FROM milestones
            """, parameters(filter), (rs, row) -> new PairCounts(rs.getLong("applied"), rs.getLong("interviewed"),
                rs.getLong("interviews"), rs.getLong("offered"), rs.getLong("offers"), rs.getLong("hired")));
    }

    private MapSqlParameterSource parameters(RecruitmentReportFilter filter) {
        String candidates = filter.candidateIds() == null ? null :
            "{" + String.join(",", filter.candidateIds().stream().map(UUID::toString).toList()) + "}";
        return new MapSqlParameterSource()
            .addValue("start", OffsetDateTime.ofInstant(filter.startInclusive(), ZoneOffset.UTC))
            .addValue("end", OffsetDateTime.ofInstant(filter.endExclusive(), ZoneOffset.UTC))
            .addValue("company", filter.companyId()).addValue("job", filter.jobId()).addValue("candidates", candidates);
    }
}
