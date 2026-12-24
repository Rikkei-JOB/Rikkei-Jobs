package com.rikkei.jobs.learning.client;

import java.util.List;

/** Thông tin một khoá học trả về từ hệ thống LMS. */
public record LmsCourse(String courseId, String name, List<String> skills, String level) {
}
