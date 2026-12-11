package com.rikkei.jobs.assessment.util;

import com.rikkei.jobs.assessment.dto.response.ComparisonFlag;
import java.math.BigDecimal;

/**
 * Lõi tính độ lệch và nhãn so sánh giữa điểm tự đánh giá và điểm đo thực tế.
 * Lớp thuần Java, không phụ thuộc Spring; toàn bộ phép tính dùng {@link BigDecimal}, không làm tròn.
 */
public final class SkillComparisonCalculator {

    /** Ngưỡng độ lệch tuyệt đối tối đa vẫn được xem là khớp ({@code |gap| <= 15} là {@link ComparisonFlag#MATCH}). */
    public static final BigDecimal THRESHOLD = BigDecimal.valueOf(15);

    private SkillComparisonCalculator() {
    }

    /**
     * Kết quả so sánh điểm tự đánh giá với điểm đo của một kỹ năng.
     *
     * @param gap  độ lệch {@code self - measured}, hoặc {@code null} nếu chưa có điểm đo
     * @param flag nhãn so sánh ({@code OVER}/{@code UNDER}/{@code MATCH}), hoặc {@code null} nếu chưa có điểm đo
     */
    public record Result(BigDecimal gap, ComparisonFlag flag) {
    }

    /**
     * Tính độ lệch {@code gap = self - measured} và gán nhãn so sánh theo ngưỡng {@link #THRESHOLD}.
     *
     * @param measured điểm đo thực tế (có thể {@code null} nếu chưa có dữ liệu đo)
     * @param self     điểm tự đánh giá (bắt buộc khác {@code null})
     * @return {@link Result} chứa độ lệch và nhãn; cả hai đều {@code null} khi {@code measured == null}
     * @throws IllegalArgumentException nếu {@code self == null}
     */
    public static Result compare(BigDecimal measured, BigDecimal self) {
        if (self == null) {
            throw new IllegalArgumentException("Điểm tự đánh giá không được để trống");
        }
        if (measured == null) {
            return new Result(null, null);
        }

        BigDecimal gap = self.subtract(measured);
        ComparisonFlag flag;
        if (gap.abs().compareTo(THRESHOLD) > 0) {
            flag = gap.signum() > 0 ? ComparisonFlag.OVER : ComparisonFlag.UNDER;
        } else {
            flag = ComparisonFlag.MATCH;
        }
        return new Result(gap, flag);
    }
}
