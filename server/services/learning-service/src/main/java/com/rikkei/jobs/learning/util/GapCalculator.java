package com.rikkei.jobs.learning.util;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Lõi tính khoảng thiếu năng lực. Lớp thuần Java, không phụ thuộc Spring.
 *
 * <p>Chỉ nhận điểm xác minh (verified_score); điểm tự khai không bao giờ được truyền vào đây.
 * Toàn bộ phép tính dùng BigDecimal/số nguyên, không dùng double.
 */
public final class GapCalculator {

    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);
    private static final BigDecimal HIGH_THRESHOLD = BigDecimal.valueOf(20);
    private static final BigDecimal MEDIUM_THRESHOLD = BigDecimal.TEN;

    /** gap giảm dần; bằng nhau thì bắt buộc trước; vẫn bằng thì code tăng dần. */
    private static final Comparator<GapItem> ORDER = Comparator
            .comparing(GapItem::gap, Comparator.reverseOrder())
            .thenComparing(GapItem::mandatory, Comparator.reverseOrder())
            .thenComparing(GapItem::code);

    private GapCalculator() {
    }

    /**
     * @param requirements  yêu cầu của vị trí (không bị sửa)
     * @param verifiedScores điểm xác minh theo skillId (không bị sửa); thiếu coi như 0
     */
    public static GapOutcome calculate(List<GapRequirement> requirements,
                                       Map<UUID, BigDecimal> verifiedScores) {
        List<GapItem> items = new ArrayList<>(requirements.size());
        int achieved = 0;
        for (GapRequirement r : requirements) {
            BigDecimal score = verifiedScores.get(r.skillId());
            BigDecimal current = score == null ? ZERO : score.setScale(2, RoundingMode.HALF_UP);
            BigDecimal required = BigDecimal.valueOf(r.required()).setScale(2);
            BigDecimal gap = required.compareTo(current) > 0 ? required.subtract(current) : ZERO;
            if (gap.signum() == 0) {
                achieved++;
            }
            items.add(new GapItem(r.skillId(), r.code(), r.mandatory(), r.required(),
                    current, gap, priority(r.mandatory(), gap)));
        }
        items.sort(ORDER);
        return new GapOutcome(readiness(achieved, items.size()), List.copyOf(items));
    }

    private static GapPriority priority(boolean mandatory, BigDecimal gap) {
        if (mandatory && gap.compareTo(HIGH_THRESHOLD) > 0) {
            return GapPriority.HIGH;
        }
        if (gap.compareTo(MEDIUM_THRESHOLD) > 0) {
            return GapPriority.MEDIUM;
        }
        return GapPriority.LOW;
    }

    /** achieved * 100 / total, làm tròn HALF_UP bằng số nguyên; không có kỹ năng thì 0. */
    private static int readiness(int achieved, int total) {
        if (total == 0) {
            return 0;
        }
        return (int) ((achieved * 200L + total) / (2L * total));
    }
}
