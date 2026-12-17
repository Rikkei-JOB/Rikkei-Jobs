package com.rikkei.jobs.recruitment.report;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record RecruitmentReportFilter(LocalDate from, LocalDate to, Instant startInclusive, Instant endExclusive,
                                      UUID companyId, UUID jobId, String courseName, List<UUID> candidateIds) {}
