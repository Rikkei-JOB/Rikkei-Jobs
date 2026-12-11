package com.rikkei.jobs.learning.mapper;

import com.rikkei.jobs.learning.dto.response.CourseOptionResponse;
import com.rikkei.jobs.learning.dto.response.CourseSuggestionItemResponse;
import com.rikkei.jobs.learning.dto.response.CourseSuggestionResponse;
import com.rikkei.jobs.learning.dto.response.EnrollmentSummaryResponse;
import com.rikkei.jobs.learning.dto.response.GapItemResponse;
import com.rikkei.jobs.learning.dto.response.TargetResponse;
import com.rikkei.jobs.learning.entity.Enrollment;
import com.rikkei.jobs.learning.entity.SkillCourseMapping;
import com.rikkei.jobs.learning.entity.SkillLevel;
import java.util.List;
import org.springframework.stereotype.Component;

/** Lắp các DTO của API gợi ý khoá học từ ghi danh, ánh xạ khoá học và kết quả phân tích khoảng thiếu. */
@Component
public class CourseSuggestionMapper {

    /** Tóm tắt ghi danh; trả {@code null} khi chưa ghi danh. */
    public EnrollmentSummaryResponse summary(Enrollment enrollment) {
        if (enrollment == null) {
            return null;
        }
        return new EnrollmentSummaryResponse(
                enrollment.getSkillId(),
                enrollment.getStatus(),
                enrollment.getProgress(),
                enrollment.getScore(),
                enrollment.getEnrolledAt(),
                enrollment.getCompletedAt());
    }

    /** Một khoá học gợi ý; {@code courseName} là tên lấy từ mock LMS do người gọi truyền vào. */
    public CourseOptionResponse option(SkillCourseMapping mapping, String courseName, Enrollment enrollmentOrNull) {
        return new CourseOptionResponse(
                mapping.getLmsCourseId(),
                courseName,
                mapping.getLessonHint(),
                mapping.getLevelFrom(),
                mapping.getLevelTo(),
                summary(enrollmentOrNull));
    }

    /** Gợi ý cho một kỹ năng thiếu; danh sách khoá học được sao chép thành bất biến. */
    public CourseSuggestionItemResponse item(GapItemResponse gap, SkillLevel level, List<CourseOptionResponse> courses) {
        return new CourseSuggestionItemResponse(
                gap.skill(),
                gap.current(),
                gap.required(),
                gap.gap(),
                level,
                List.copyOf(courses));
    }

    /** Kết quả gợi ý toàn bộ; danh sách mục được sao chép thành bất biến. */
    public CourseSuggestionResponse response(TargetResponse target, List<CourseSuggestionItemResponse> items) {
        return new CourseSuggestionResponse(target, List.copyOf(items));
    }
}
