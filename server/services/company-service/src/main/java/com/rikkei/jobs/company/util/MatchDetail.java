package com.rikkei.jobs.company.util;

import com.rikkei.jobs.company.util.MatchCalculator.MatchResult;
import com.rikkei.jobs.company.util.MatchCalculator.SkillMatch;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Cột detail (JSON) của match_scores mà màn tìm ứng viên (DN-03, NT-16) đọc và ghi. Phải giữ đúng tên trường như
 * {@code MatchServiceImpl.Detail} (DN-06/DN-04), để màn chi tiết điểm khớp dùng lại được dòng do màn tìm ghi và ngược lại.
 * {@code inputs} là đầu vào đã dùng để tính: DN-06 so với điểm hiện tại để biết bản đệm còn đúng hay không.
 */
public final class MatchDetail {
    private MatchDetail() {
    }

    /** Dữ liệu vào của một kỹ năng JD; verifiedScore null = ứng viên chưa có điểm xác thực. */
    public record Input(UUID skillId, boolean required, int minScore, BigDecimal verifiedScore) {
    }

    public record Item(UUID skillId, String skill, boolean required, int minScore, BigDecimal candidateScore) {
    }

    public record Detail(List<Input> inputs, boolean belowMinimum, List<Item> met, List<Item> missing) {
    }

    public static List<Item> items(List<SkillMatch> matches) {
        return matches.stream()
                .map(m -> new Item(m.skillId(), m.skill(), m.required(), m.minScore(), m.candidateScore()))
                .toList();
    }

    /** Dựng lại kết quả tính từ bản đệm, để màn tìm hiển thị kỹ năng đạt/thiếu mà không tính lại. */
    public static MatchResult toResult(int score, Detail detail) {
        return new MatchResult(score, detail.belowMinimum(), matches(detail.met()), matches(detail.missing()));
    }

    private static List<SkillMatch> matches(List<Item> items) {
        return (items == null ? List.<Item>of() : items).stream()
                .map(i -> new SkillMatch(i.skillId(), i.skill(), i.required(), i.minScore(), i.candidateScore()))
                .toList();
    }
}
