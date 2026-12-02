package com.rikkei.jobs.learning.dto.response;

import java.util.UUID;

/** Thông tin vị trí mục tiêu mẫu kèm tổng số kỹ năng yêu cầu của vị trí đó. */
public record TargetPositionResponse(
        UUID id,
        String code,
        String name,
        String description,
        int skillCount) {
}
