package com.rikkei.jobs.learning.client;

/** Thông tin lớp, khoá của ứng viên lấy từ hồ sơ ở profile-service. */
public record CohortInfo(String fullName, String classCode, String courseName) {
}
