package com.rikkei.jobs.learning.dto.response;

import java.util.List;

/** Kết quả gợi ý khoá học cho mục tiêu của ứng viên. */
public record CourseSuggestionResponse(TargetResponse target, List<CourseSuggestionItemResponse> items) {
}
