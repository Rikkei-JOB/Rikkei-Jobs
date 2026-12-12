package com.rikkei.jobs.profile.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Yêu cầu ghi bằng chứng khoá học LMS hoàn thành (điểm theo thang 0-100, sourceRef bắt đầu bằng DT02:). */
public record LmsCourseEvidenceRequest(String sourceRef, UUID skillId, String title, BigDecimal score,
                                       BigDecimal weight, Instant recordedAt) { }
