package com.rikkei.jobs.learning.dto.response;

import java.util.UUID;

/** Thông tin định danh và tên hiển thị của một kỹ năng trong kết quả phân tích khoảng thiếu. */
public record SkillRefResponse(UUID id, String code, String name) {
}
