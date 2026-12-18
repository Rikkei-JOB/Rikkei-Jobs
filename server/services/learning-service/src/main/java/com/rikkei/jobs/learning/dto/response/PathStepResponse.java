package com.rikkei.jobs.learning.dto.response;

import com.rikkei.jobs.learning.entity.StepStatus;
import java.time.Instant;

/** Một bước của lộ trình; {@code doneAt} và {@code enrollment} là {@code null} khi chưa có. */
public record PathStepResponse(
        int order,
        SkillRefResponse skill,
        boolean mandatory,
        PathCourseResponse course,
        StepStatus status,
        Instant doneAt,
        EnrollmentSummaryResponse enrollment) {
}
