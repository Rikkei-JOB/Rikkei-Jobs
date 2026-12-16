package com.rikkei.jobs.recruitment.report;

import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.common.config.exception.ForbiddenException;
import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.recruitment.client.RecruitmentReportSources;
import com.rikkei.jobs.recruitment.client.RecruitmentReportSources.JobName;
import com.rikkei.jobs.recruitment.client.RecruitmentReportSources.ViewFilter;
import com.rikkei.jobs.recruitment.report.RecruitmentReportResponse.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class RecruitmentReportService {
    private static final int MAX_REPORT_DAYS = 3660;
    private static final ZoneId REPORT_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private final RecruitmentReportRepository repository;
    private final RecruitmentReportSources sources;

    public RecruitmentReportService(RecruitmentReportRepository repository, RecruitmentReportSources sources) {
        this.repository = repository;
        this.sources = sources;
    }

    public record Result(RecruitmentReportFilter filter, RecruitmentReportResponse report) {}

    public Result generate(RecruitmentReportQuery query, AuthPrincipal principal) {
        boolean hr = principal.getRole() == Role.HR;
        if (hr && principal.getCompanyId() == null) {
            throw new ForbiddenException("Tài khoản HR chưa có doanh nghiệp.");
        }
        LocalDate from = query.from();
        LocalDate to = query.to();
        if (from == null && to == null) {
            to = LocalDate.now(REPORT_ZONE);
            from = to.minusDays(29);
        }
        if (from == null || to == null || from.isAfter(to) || from.getYear() < 1 || to.getYear() > 9999) {
            throw new BadRequestException("Khoảng ngày báo cáo không hợp lệ.");
        }

        if (ChronoUnit.DAYS.between(from, to) >= MAX_REPORT_DAYS) {
            throw new BadRequestException("Khoảng ngày báo cáo tối đa 3.660 ngày.");
        }
        UUID company = hr ? principal.getCompanyId() : parseCompanyId(query.companyId());
        String course = hr || query.courseName() == null || query.courseName().isBlank()
            ? null : query.courseName().strip();
        List<UUID> candidates = course == null ? null : sources.candidates(course);
        var filter = new RecruitmentReportFilter(from, to, from.atStartOfDay(REPORT_ZONE).toInstant(),
            to.plusDays(1).atStartOfDay(REPORT_ZONE).toInstant(), company, query.jobId(), course, candidates);

        var jobs = new HashMap<UUID, Counts>();
        var days = new HashMap<LocalDate, Counts>();
        var names = new HashMap<UUID, JobName>();
        var needsMetadata = new ArrayList<UUID>();

        for (var row : sources.views(new ViewFilter(filter.startInclusive(), filter.endExclusive(),
            company, filter.jobId(), candidates))) {
            names.put(row.jobId(), new JobName(row.companyId(), row.companyName(), row.jobId(), row.jobTitle()));
            add(jobs, row.jobId(), new Counts(row.views(), 0, 0, 0, 0));
            add(days, row.day(), new Counts(row.views(), 0, 0, 0, 0));
        }
        var aggregates = repository.aggregate(filter);
        for (var row : aggregates.activity()) {
            if (names.putIfAbsent(row.jobId(),
                new JobName(row.companyId(), row.companyName(), row.jobId(), row.jobTitle())) == null) {
                needsMetadata.add(row.jobId());
            }
            add(jobs, row.jobId(), row.counts());
            add(days, row.day(), row.counts());
        }
        for (JobName current : sources.names(needsMetadata)) {
            JobName previous = names.get(current.jobId());
            if (previous != null && previous.companyId().equals(current.companyId())) names.put(current.jobId(), current);
        }

        Counts totals = jobs.values().stream().reduce(Counts.ZERO, Counts::plus);
        var pairs = aggregates.pairs();
        var conversions = List.of(
            conversion(Step.VIEW, Step.APPLICATION, totals.applications(), totals.views(), Unit.APPLICATIONS_PER_100_VIEWS),
            conversion(Step.APPLICATION, Step.INTERVIEW, pairs.interviewed(), pairs.applied(), Unit.PERCENT),
            conversion(Step.INTERVIEW, Step.OFFER, pairs.offered(), pairs.interviews(), Unit.PERCENT),
            conversion(Step.OFFER, Step.HIRED, pairs.hired(), pairs.offers(), Unit.PERCENT)
        );
        var funnel = new ArrayList<FunnelStep>();
        funnel.add(new FunnelStep(Step.VIEW, totals.views(), null));
        for (var pair : conversions) funnel.add(new FunnelStep(pair.toStep(), totals.at(pair.toStep()), pair.rate()));

        var companies = new HashMap<UUID, Counts>();
        var companyNames = new HashMap<UUID, String>();
        var byJob = new ArrayList<JobRow>();
        names.values().stream().sorted(Comparator.comparing(JobName::jobTitle).thenComparing(JobName::jobId))
            .forEach(name -> {
                Counts count = jobs.get(name.jobId());
                byJob.add(new JobRow(name.jobId(), name.jobTitle(), name.companyId(), name.companyName(), count));
                companyNames.putIfAbsent(name.companyId(), name.companyName());
                add(companies, name.companyId(), count);
            });
        var byCompany = companies.entrySet().stream()
            .map(e -> new CompanyRow(e.getKey(), companyNames.get(e.getKey()), e.getValue()))
            .sorted(Comparator.comparing(CompanyRow::companyName).thenComparing(CompanyRow::companyId)).toList();
        var byDay = from.datesUntil(to.plusDays(1))
            .map(day -> new DayRow(day, days.getOrDefault(day, Counts.ZERO))).toList();

        return new Result(filter, new RecruitmentReportResponse(totals, funnel, conversions, byJob, byCompany, byDay));
    }

    private static UUID parseCompanyId(String companyId) {
        if (companyId == null || companyId.isBlank()) return null;
        try {
            return UUID.fromString(companyId);
        } catch (IllegalArgumentException ex) {
            throw new BadRequestException("ID doanh nghiệp không hợp lệ.");
        }
    }

    private static <K> void add(Map<K, Counts> target, K key, Counts count) {
        target.merge(key, count, Counts::plus);
    }

    private static Conversion conversion(Step from, Step to, long numerator, long denominator, Unit unit) {
        BigDecimal rate = denominator == 0 ? null : BigDecimal.valueOf(numerator).movePointRight(2)
            .divide(BigDecimal.valueOf(denominator), 2, RoundingMode.HALF_UP);
        return new Conversion(from, to, numerator, denominator, rate, unit);
    }
}
