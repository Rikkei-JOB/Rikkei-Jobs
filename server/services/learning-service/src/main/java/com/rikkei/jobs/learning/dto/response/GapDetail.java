package com.rikkei.jobs.learning.dto.response;

import com.rikkei.jobs.learning.client.CatalogSkill;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Kết quả phân tích chi tiết: phân tích khoảng thiếu, radar gồm cả kỹ năng đã đạt, và danh mục kỹ năng đã dùng. */
public record GapDetail(
        GapAnalysisResponse analysis,
        List<RadarSkillResponse> radar,
        Map<UUID, CatalogSkill> catalog) {
}
