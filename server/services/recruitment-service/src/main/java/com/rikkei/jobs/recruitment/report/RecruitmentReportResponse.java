package com.rikkei.jobs.recruitment.report;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record RecruitmentReportResponse(
    Counts totals, List<FunnelStep> funnel, List<Conversion> conversions,
    List<JobRow> byJob, List<CompanyRow> byCompany, List<DayRow> byDay
) {
    public enum Step { VIEW, APPLICATION, INTERVIEW, OFFER, HIRED }
    public enum Unit { PERCENT, APPLICATIONS_PER_100_VIEWS }

    public record Counts(long views, long applications, long interviews, long offers, long hires) {
        static final Counts ZERO = new Counts(0, 0, 0, 0, 0);

        Counts plus(Counts other) {
            return new Counts(views + other.views, applications + other.applications,
                interviews + other.interviews, offers + other.offers, hires + other.hires);
        }

        long at(Step step) {
            return switch (step) {
                case VIEW -> views;
                case APPLICATION -> applications;
                case INTERVIEW -> interviews;
                case OFFER -> offers;
                case HIRED -> hires;
            };
        }
    }

    public record FunnelStep(Step step, long count, BigDecimal rate) {}
    public record Conversion(Step fromStep, Step toStep, long numerator, long denominator, BigDecimal rate, Unit unit) {}
    public record JobRow(UUID jobId, String jobTitle, UUID companyId, String companyName, Counts counts) {}
    public record CompanyRow(UUID companyId, String companyName, Counts counts) {}
    public record DayRow(LocalDate day, Counts counts) {}
}
