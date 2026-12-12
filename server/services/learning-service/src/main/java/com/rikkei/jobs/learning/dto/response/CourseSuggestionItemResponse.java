package com.rikkei.jobs.learning.dto.response;

import com.rikkei.jobs.learning.entity.SkillLevel;
import java.math.BigDecimal;
import java.util.List;

/**
 * Gợi ý khoá học cho một kỹ năng còn thiếu: điểm hiện tại, điểm yêu cầu, khoảng thiếu,
 * bậc hiện tại và danh sách khoá học gợi ý.
 */
public record CourseSuggestionItemResponse(
        SkillRefResponse skill,
        BigDecimal current,
        int required,
        BigDecimal gap,
        SkillLevel level,
        List<CourseOptionResponse> courses) {
}
