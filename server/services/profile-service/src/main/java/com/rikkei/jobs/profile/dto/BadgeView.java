package com.rikkei.jobs.profile.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * Thông tin huy hiệu trả về cho API.
 *
 * @param badgeId mã định danh huy hiệu
 * @param code mã huy hiệu
 * @param name tên hiển thị của huy hiệu
 * @param icon tên biểu tượng của huy hiệu
 * @param condition câu mô tả điều kiện đạt huy hiệu
 * @param grantedAt thời điểm được cấp huy hiệu
 * @param revokedAt thời điểm bị thu hồi; {@code null} khi huy hiệu đang có hiệu lực
 */
public record BadgeView(
        UUID badgeId,
        String code,
        String name,
        String icon,
        String condition,
        Instant grantedAt,
        Instant revokedAt) { }
