package com.rikkei.jobs.learning.dto.response;

/** Khoá học của một bước lộ trình; {@code lessonHint} là {@code null} khi không có ánh xạ. */
public record PathCourseResponse(String lmsCourseId, String name, String lessonHint) {
}
