package com.rikkei.jobs.learning.mapper;

import com.rikkei.jobs.learning.client.CatalogSkill;
import com.rikkei.jobs.learning.dto.response.GapAnalysisResponse;
import com.rikkei.jobs.learning.dto.response.GapItemResponse;
import com.rikkei.jobs.learning.dto.response.RadarSkillResponse;
import com.rikkei.jobs.learning.dto.response.SkillRefResponse;
import com.rikkei.jobs.learning.dto.response.TargetResponse;
import com.rikkei.jobs.learning.entity.GapResult;
import com.rikkei.jobs.learning.entity.TargetType;
import com.rikkei.jobs.learning.util.GapItem;
import com.rikkei.jobs.learning.util.GapOutcome;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Chuyển đổi kết quả tính khoảng thiếu sang DTO phản hồi API và các bản ghi {@link GapResult} để lưu. */
@Component
public class GapAnalysisMapper {

    /**
     * Tra cứu thông tin kỹ năng trong danh mục để tạo {@link SkillRefResponse}.
     * Nếu có trong danh mục thì dùng {@code code} và {@code name} (dùng {@code code} khi {@code name} rỗng hoặc null);
     * nếu không có thì cả {@code code} và {@code name} đều là chuỗi {@code skillId}.
     */
    public SkillRefResponse skillRef(UUID skillId, Map<UUID, CatalogSkill> catalog) {
        CatalogSkill entry = catalog == null ? null : catalog.get(skillId);
        if (entry == null) {
            String fallback = skillId.toString();
            return new SkillRefResponse(skillId, fallback, fallback);
        }
        String name = (entry.name() == null || entry.name().isBlank()) ? entry.code() : entry.name();
        return new SkillRefResponse(skillId, entry.code(), name);
    }

    /**
     * Ánh xạ kết quả tính khoảng thiếu sang {@link GapAnalysisResponse};
     * chỉ giữ lại các kỹ năng còn thiếu ({@code gap > 0}) theo đúng thứ tự của {@code outcome.items()}.
     */
    public GapAnalysisResponse toResponse(
            TargetResponse target, GapOutcome outcome, Map<UUID, CatalogSkill> catalog) {
        List<GapItemResponse> items = outcome.items().stream()
                .filter(item -> item.gap().signum() > 0)
                .map(item -> toItemResponse(item, catalog))
                .toList();
        return new GapAnalysisResponse(target, outcome.readiness(), items);
    }

    /** Tạo danh sách radar cho mọi kỹ năng trong kết quả (kể cả đã đạt, {@code gap = 0}), giữ nguyên thứ tự. */
    public List<RadarSkillResponse> toRadar(GapOutcome outcome, Map<UUID, CatalogSkill> catalog) {
        return outcome.items().stream()
                .map(item -> new RadarSkillResponse(skillRef(item.skillId(), catalog), item.current(), item.required()))
                .toList();
    }

    /**
     * Chuyển mọi kỹ năng trong kết quả phân tích (kể cả đã đạt có {@code gap = 0}) sang danh sách {@link GapResult}
     * giữ nguyên thứ tự để lưu ảnh chụp vào cơ sở dữ liệu.
     */
    public List<GapResult> toRows(
            UUID userId, TargetType targetType, UUID targetId, GapOutcome outcome, Instant computedAt) {
        return outcome.items().stream()
                .map(item -> new GapResult(
                        userId,
                        targetType,
                        targetId,
                        item.skillId(),
                        item.mandatory(),
                        item.required(),
                        item.current(),
                        item.gap(),
                        computedAt))
                .toList();
    }

    private GapItemResponse toItemResponse(GapItem item, Map<UUID, CatalogSkill> catalog) {
        return new GapItemResponse(
                skillRef(item.skillId(), catalog),
                item.mandatory(),
                item.required(),
                item.current(),
                item.gap(),
                item.priority());
    }
}
