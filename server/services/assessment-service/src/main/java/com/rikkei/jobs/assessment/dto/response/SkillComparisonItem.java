package com.rikkei.jobs.assessment.dto.response;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Một dòng so sánh giữa điểm đo thực tế và điểm tự đánh giá của một kỹ năng.
 *
 * @param skill thông tin định danh kỹ năng được so sánh
 * @param measured điểm đã xác minh (null khi chưa có dữ liệu đo)
 * @param self điểm tự chấm của ứng viên
 * @param gap độ lệch {@code self − measured} (null khi chưa có điểm đo)
 * @param flag nhãn so sánh giữa điểm tự chấm và điểm đo (null khi chưa có điểm đo)
 */
public record SkillComparisonItem(
        SkillRef skill,
        BigDecimal measured,
        BigDecimal self,
        BigDecimal gap,
        ComparisonFlag flag) {

    /** Thông tin định danh rút gọn của một kỹ năng. */
    public record SkillRef(UUID id, String code, String name) {
    }
}
