package com.rikkei.jobs.assessment.client;

import java.math.BigDecimal;
import java.time.Instant;

/** Một bản ghi bằng chứng kỹ năng gửi sang profile-service; khớp body của endpoint mentor-skills. */
public record MentorSkillRecord(
        String skillCode,
        BigDecimal score,
        BigDecimal weight,
        String title,
        Instant recordedAt,
        String sourceRef) {}
