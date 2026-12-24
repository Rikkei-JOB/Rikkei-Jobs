package com.rikkei.jobs.learning.dto.response;

import java.time.Instant;
import java.util.UUID;

/**
 * Một lộ trình đã lưu trữ trong lịch sử của ứng viên (không kèm radar và danh sách bước).
 * {@code readinessAtStart} là mức sẵn sàng lúc bắt đầu lộ trình đó.
 */
public record LearningPathHistoryItemResponse(
        UUID id,
        TargetResponse target,
        Instant createdAt,
        Instant archivedAt,
        int readinessAtStart,
        PathProgressResponse progress) {
}
