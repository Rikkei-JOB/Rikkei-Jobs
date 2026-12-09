package com.rikkei.jobs.assessment.dto.response;

/** Nhãn so sánh giữa điểm tự đánh giá và điểm đo thực tế của một kỹ năng. */
public enum ComparisonFlag {
    /** Tự đánh giá cao hơn thực tế (vượt ngưỡng cho phép). */
    OVER,
    /** Tự đánh giá thấp hơn thực tế (vượt ngưỡng cho phép). */
    UNDER,
    /** Sai lệch giữa tự đánh giá và thực tế nằm trong ngưỡng cho phép. */
    MATCH
}
