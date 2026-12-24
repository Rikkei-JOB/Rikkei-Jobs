package com.rikkei.jobs.learning.dto.response;

import java.util.List;

/**
 * Kết quả phân tích khoảng thiếu hụt năng lực của ứng viên cho một mục tiêu.
 * {@code readiness} là phần trăm kỹ năng đã đạt; {@code items} chỉ gồm các kỹ năng còn thiếu ({@code gap > 0}).
 */
public record GapAnalysisResponse(
        TargetResponse target,
        int readiness,
        List<GapItemResponse> items) {
}
