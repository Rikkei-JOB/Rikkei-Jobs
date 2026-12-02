package com.rikkei.jobs.learning.util;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Kết quả so sánh một kỹ năng. {@code current} và {@code gap} luôn có scale 2;
 * {@code current} là điểm xác minh (verified_score) đã làm tròn.
 */
public record GapItem(UUID skillId, String code, boolean mandatory, int required,
                      BigDecimal current, BigDecimal gap, GapPriority priority) {

    /** Đạt khi không còn khoảng thiếu (current >= required). */
    public boolean achieved() {
        return gap.signum() == 0;
    }
}
