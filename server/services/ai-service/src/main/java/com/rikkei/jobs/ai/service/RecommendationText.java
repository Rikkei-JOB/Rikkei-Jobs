package com.rikkei.jobs.ai.service;

import com.rikkei.jobs.ai.client.CompanyMatchClient.JobMatch;
import com.rikkei.jobs.ai.client.CompanyMatchClient.SkillMatch;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/** Dựng prompt và câu mặc định cho gợi ý việc làm (AI-01). */
final class RecommendationText {

    static final int MAX_WORDS = 60;

    private RecommendationText() {
    }

    /**
     * Prompt chỉ chứa tên kỹ năng, điểm đã xác thực của ứng viên và mức yêu cầu của JD.
     * Cố ý không đưa tên JD, công ty, hay bất kỳ thông tin nào của ứng viên (tên, email, phone, id).
     */
    static String prompt(JobMatch m) {
        return """
                Bạn là trợ lý nghề nghiệp. Viết cho ứng viên một đoạn tiếng Việt, tối đa %d từ, nói vì sao vị trí \
                này phù hợp và còn thiếu kỹ năng gì. Chỉ dùng dữ liệu dưới đây, không bịa thêm, không dùng gạch đầu dòng.
                Điểm khớp: %d/100.
                Kỹ năng đã đạt (điểm ứng viên/mức yêu cầu): %s.
                Kỹ năng chưa đạt (điểm ứng viên/mức yêu cầu): %s."""
                .formatted(MAX_WORDS, m.score(), describe(m.met()), describe(m.missing()));
    }

    /** Câu dùng khi AI lỗi, quá hạn, hoặc JD ngoài top 5. */
    static String fallback(JobMatch m) {
        List<String> met = names(m.met());
        List<String> missing = names(m.missing());
        int total = met.size() + missing.size();
        if (total == 0) {
            return "Vị trí này chưa khai báo kỹ năng yêu cầu; điểm khớp %d%%.".formatted(m.score());
        }
        if (missing.isEmpty()) {
            return "Bạn đạt đủ %d/%d kỹ năng JD yêu cầu: %s.".formatted(met.size(), total, String.join(", ", met));
        }
        if (met.isEmpty()) {
            return "Bạn chưa đạt kỹ năng nào JD yêu cầu. Cần bổ sung: %s.".formatted(String.join(", ", missing));
        }
        return "Bạn đạt %d/%d kỹ năng JD yêu cầu (%s). Còn thiếu hoặc chưa đủ mức: %s.".formatted(
                met.size(), total, String.join(", ", met), String.join(", ", missing));
    }

    /** Mô hình không phải lúc nào cũng nghe lời: cắt cứng về {@link #MAX_WORDS} từ. */
    static String limitWords(String text) {
        String[] words = text.trim().split("\\s+");
        if (words.length <= MAX_WORDS) {
            return text.trim();
        }
        return String.join(" ", Arrays.copyOf(words, MAX_WORDS)) + "…";
    }

    static List<String> names(List<SkillMatch> skills) {
        return skills == null ? List.of() : skills.stream().map(SkillMatch::skill).toList();
    }

    private static String describe(List<SkillMatch> skills) {
        if (skills == null || skills.isEmpty()) {
            return "không có";
        }
        return skills.stream()
                .map(s -> "%s %s/%d%s".formatted(s.skill(), score(s.candidateScore()), s.minScore(),
                        s.required() ? " (bắt buộc)" : ""))
                .collect(Collectors.joining("; "));
    }

    private static String score(BigDecimal value) {
        return value == null ? "0" : value.setScale(0, RoundingMode.HALF_UP).toPlainString();
    }
}
