package com.rikkei.jobs.learning.util;

import com.rikkei.jobs.learning.entity.EnrollmentStatus;
import java.util.UUID;

/**
 * Bộ lọc danh sách đào tạo bổ sung. Mọi trường có thể null (không lọc); chuỗi đã {@code strip()},
 * chuỗi rỗng được caller đổi thành null.
 */
public record UpskillingFilter(
        String courseName, String classCode, EnrollmentStatus status, UUID skillId) {}
