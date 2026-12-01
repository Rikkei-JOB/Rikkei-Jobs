package com.rikkei.jobs.company.util;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** NT-16: chuỗi để tìm không phân biệt hoa thường và dấu tiếng Việt ("nguyen van" khớp "Nguyễn Văn"). */
public final class SearchText {
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern SPACES = Pattern.compile("\\s+");

    private SearchText() {
    }

    public static String normalize(String value) {
        if (value == null) {
            return "";
        }
        String folded = Normalizer.normalize(value, Normalizer.Form.NFD);
        folded = MARKS.matcher(folded).replaceAll("").replace('đ', 'd').replace('Đ', 'D');
        return SPACES.matcher(folded.toLowerCase(Locale.ROOT)).replaceAll(" ").strip();
    }

    /** Mẫu LIKE chứa chuỗi đã chuẩn hoá; thoát %, _ và \ để người dùng gõ ký tự đặc biệt không thành ký tự đại diện. */
    public static String containsPattern(String query) {
        String normalized = normalize(query).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + normalized + "%";
    }
}
