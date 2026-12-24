package com.rikkei.jobs.learning.dto.response;

import java.util.List;

/** Tổng hợp đào tạo bổ sung: số đang học, số đã hoàn thành và các kỹ năng thiếu nhiều nhất. */
public record UpskillingSummaryResponse(
        long learningCount, long completedCount, List<TopMissingSkillResponse> topMissingSkills) {
}
