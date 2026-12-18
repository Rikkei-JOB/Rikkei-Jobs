package com.rikkei.jobs.learning.dto.response;

import com.rikkei.jobs.learning.entity.LearningPathStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Lộ trình học của ứng viên: mục tiêu, tiến độ, mức sẵn sàng, các bước và kỹ năng chưa có khoá học.
 * {@code radar} là null khi không tính được; {@code synced} cho biết lần đồng bộ ghi danh có thành công.
 */
public record LearningPathResponse(
        UUID id,
        LearningPathStatus status,
        TargetResponse target,
        Instant createdAt,
        PathProgressResponse progress,
        ReadinessResponse readiness,
        List<PathStepResponse> steps,
        List<UncoveredSkillResponse> uncovered,
        List<RadarSkillResponse> radar,
        Boolean synced) {
}
