package com.rikkei.jobs.learning.dto.response;

import com.rikkei.jobs.learning.util.GapPriority;
import java.math.BigDecimal;

/**
 * Chi tiết một kỹ năng còn thiếu trong kết quả phân tích.
 * {@code mandatory} là cờ kỹ năng bắt buộc; {@code required} là mức điểm yêu cầu;
 * {@code current} là điểm xác minh hiện tại và {@code gap} là điểm còn thiếu,
 * đều biểu diễn với hai chữ số thập phân.
 */
public record GapItemResponse(
        SkillRefResponse skill,
        boolean mandatory,
        int required,
        BigDecimal current,
        BigDecimal gap,
        GapPriority priority) {
}
