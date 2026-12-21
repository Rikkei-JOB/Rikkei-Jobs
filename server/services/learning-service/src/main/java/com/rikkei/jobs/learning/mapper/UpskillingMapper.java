package com.rikkei.jobs.learning.mapper;

import com.rikkei.jobs.learning.dto.response.CandidateRefResponse;
import com.rikkei.jobs.learning.dto.response.CourseRefResponse;
import com.rikkei.jobs.learning.dto.response.MissingSkillResponse;
import com.rikkei.jobs.learning.dto.response.TargetResponse;
import com.rikkei.jobs.learning.dto.response.TopMissingSkillResponse;
import com.rikkei.jobs.learning.dto.response.UpskillingEnrollmentResponse;
import com.rikkei.jobs.learning.dto.response.UpskillingRowResponse;
import com.rikkei.jobs.learning.dto.response.UpskillingSummaryResponse;
import com.rikkei.jobs.learning.entity.CandidateCohort;
import com.rikkei.jobs.learning.entity.EnrollmentStatus;
import com.rikkei.jobs.learning.repository.UpskillingQueryRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Lắp các DTO của màn đào tạo bổ sung từ dữ liệu đã nạp. */
@Component
public class UpskillingMapper {

    /** Lắp một dòng ứng viên; danh sách {@code null} được thay bằng danh sách rỗng bất biến. */
    public UpskillingRowResponse toRow(
            CandidateCohort cohort,
            TargetResponse target,
            List<MissingSkillResponse> missingSkills,
            List<UpskillingEnrollmentResponse> enrollments,
            Integer readiness) {
        return new UpskillingRowResponse(
                new CandidateRefResponse(cohort.getUserId(), cohort.getFullName()),
                cohort.getClassCode(),
                cohort.getCourseName(),
                target,
                missingSkills == null ? List.of() : List.copyOf(missingSkills),
                enrollments == null ? List.of() : List.copyOf(enrollments),
                readiness);
    }

    /** Chuyển một dòng ghi danh; tên khoá học rơi về mã LMS khi không có. */
    public UpskillingEnrollmentResponse toEnrollment(
            UpskillingQueryRepository.EnrollmentRow row, String courseName) {
        String name = courseName == null || courseName.isBlank() ? row.lmsCourseId() : courseName;
        return new UpskillingEnrollmentResponse(
                new CourseRefResponse(row.lmsCourseId(), name),
                row.progress(),
                row.score(),
                EnrollmentStatus.valueOf(row.status()));
    }

    /** Lắp kỹ năng thiếu; tên rơi về mã kỹ năng khi không có. */
    public MissingSkillResponse toMissingSkill(UUID skillId, String name, BigDecimal gap) {
        String display = name == null || name.isBlank() ? skillId.toString() : name;
        return new MissingSkillResponse(skillId, display, gap);
    }

    /** Lắp phần tổng hợp, giữ nguyên thứ tự danh sách kỹ năng thiếu. */
    public UpskillingSummaryResponse toSummary(
            long learning, long completed, List<TopMissingSkillResponse> top) {
        return new UpskillingSummaryResponse(learning, completed, top);
    }
}
