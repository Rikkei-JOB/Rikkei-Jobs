package com.rikkei.jobs.profile.dto;

import java.math.BigDecimal;
import java.time.Instant;

/** Một bằng chứng kỹ năng do mentor đánh giá (điểm đã theo thang 0-100, weight là trọng số tiêu chí). */
public record MentorSkillRecord(String skillCode, BigDecimal score, BigDecimal weight, String title,
                                Instant recordedAt, String sourceRef) { }
