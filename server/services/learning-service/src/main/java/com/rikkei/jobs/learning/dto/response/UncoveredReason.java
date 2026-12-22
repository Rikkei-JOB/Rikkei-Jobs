package com.rikkei.jobs.learning.dto.response;

/** Lý do một kỹ năng thiếu không có bước nào trong lộ trình. */
public enum UncoveredReason {
    /** Không có khoá học nào khớp bậc của kỹ năng. */
    NO_COURSE,
    /** Khoá khớp duy nhất đã được dùng cho kỹ năng ưu tiên cao hơn. */
    SHARED_COURSE
}
