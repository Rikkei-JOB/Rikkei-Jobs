package com.rikkei.jobs.learning.mapper;

import com.rikkei.jobs.learning.dto.response.EnrollmentResponse;
import com.rikkei.jobs.learning.entity.Enrollment;
import org.springframework.stereotype.Component;

/** Chuyển đổi entity {@link Enrollment} sang {@link EnrollmentResponse}. */
@Component
public class EnrollmentMapper {

    /**
     * Lắp DTO phản hồi từ bản ghi ghi danh và tên khoá học đã phân giải.
     * Cờ {@code evidenceSynced} là {@code true} khi {@code evidenceSyncedAt} khác {@code null}.
     */
    public EnrollmentResponse toResponse(Enrollment enrollment, String courseName) {
        return new EnrollmentResponse(
                enrollment.getId(),
                enrollment.getLmsCourseId(),
                courseName,
                enrollment.getSkillId(),
                enrollment.getStatus(),
                enrollment.getProgress(),
                enrollment.getScore(),
                enrollment.getEnrolledAt(),
                enrollment.getCompletedAt(),
                enrollment.getEvidenceSyncedAt() != null);
    }
}
