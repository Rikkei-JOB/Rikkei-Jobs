package com.rikkei.jobs.learning.dto.response;

import java.util.List;

/**
 * Một dòng của màn đào tạo bổ sung theo ứng viên.
 * {@code target} và {@code readiness} có thể {@code null} khi ứng viên chưa có mục tiêu hoặc chưa tính được.
 */
public record UpskillingRowResponse(
        CandidateRefResponse candidate,
        String classCode,
        String courseName,
        TargetResponse target,
        List<MissingSkillResponse> missingSkills,
        List<UpskillingEnrollmentResponse> enrollments,
        Integer readiness) {
}
