package com.rikkei.jobs.learning.util;

import java.util.List;

/**
 * Kết quả phân tích.
 *
 * @param readiness phần trăm kỹ năng đạt (số nguyên 0..100)
 * @param items     mọi kỹ năng (cả đạt) theo thứ tự: gap giảm dần, bắt buộc trước, code tăng dần
 */
public record GapOutcome(int readiness, List<GapItem> items) {

    /** Các kỹ năng còn thiếu (gap > 0), giữ nguyên thứ tự của {@link #items()}. */
    public List<GapItem> missing() {
        return items.stream().filter(i -> !i.achieved()).toList();
    }
}
