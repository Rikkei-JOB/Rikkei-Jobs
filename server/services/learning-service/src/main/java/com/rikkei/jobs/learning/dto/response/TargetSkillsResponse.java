package com.rikkei.jobs.learning.dto.response;

import com.rikkei.jobs.learning.entity.TargetType;
import java.util.List;
import java.util.UUID;

/**
 * Mục tiêu hiện tại của ứng viên và danh sách mã kỹ năng yêu cầu của vị trí đó dành cho API nội bộ.
 * {@code targetType} bằng {@code null} nghĩa là ứng viên chưa chọn mục tiêu.
 */
public record TargetSkillsResponse(TargetType targetType, String targetName, List<UUID> skillIds) {
}
