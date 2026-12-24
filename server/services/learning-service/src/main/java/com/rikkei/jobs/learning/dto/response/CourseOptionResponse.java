package com.rikkei.jobs.learning.dto.response;

import com.rikkei.jobs.learning.entity.SkillLevel;

/**
 * Một khoá học gợi ý cho kỹ năng, kèm khoảng bậc khoá giúp nâng.
 * {@code enrollment} là {@code null} khi ứng viên chưa ghi danh.
 */
public record CourseOptionResponse(
        String lmsCourseId,
        String name,
        String lessonHint,
        SkillLevel levelFrom,
        SkillLevel levelTo,
        EnrollmentSummaryResponse enrollment) {
}
