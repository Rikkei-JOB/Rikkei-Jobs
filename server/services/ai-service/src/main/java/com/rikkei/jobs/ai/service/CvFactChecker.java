package com.rikkei.jobs.ai.service;

import com.rikkei.jobs.ai.entity.AiDraft.Warning;
import com.rikkei.jobs.ai.entity.AiDraft.WarningType;
import java.util.BitSet;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Chống bịa (AI-02): tìm trong bản AI viết những kỹ năng/công nghệ và con số không có trong dữ kiện hồ sơ.
 * Cố ý không đối chiếu với JD: kỹ năng JD cần mà ứng viên không có chính là thứ mô hình dễ nhận vơ nhất.
 * Con số viết bằng chữ ("ba năm") và tên công nghệ ngoài danh mục đứng đầu câu thì không bắt được.
 */
final class CvFactChecker {

    /** Số đứng riêng, kèm % nếu có; số dính sau chữ (HTML5) là một phần của tên. */
    private static final Pattern NUMBER = Pattern.compile("(?<![\\p{L}\\d]|\\d[.,])\\d+(?:[.,]\\d+)*(?:\\s?%)?");
    private static final Pattern TOKEN = Pattern.compile("[\\p{L}\\d](?:[\\p{L}\\d+#]|\\.(?=[\\p{L}\\d]))*");
    private static final Pattern PROPER_NAME = Pattern.compile("[A-Z][A-Za-z0-9.+#]+");
    private static final Pattern SENTENCE_END = Pattern.compile("[.!?\\n]");
    private static final Set<String> COMMON = Set.of("IT", "CV");

    private CvFactChecker() {
    }

    static List<Warning> check(String output, String evidence, String targetPosition, Collection<String> skillCatalog) {
        Map<String, Warning> found = new LinkedHashMap<>();
        BitSet checked = new BitSet(output.length());

        for (String skill : skillCatalog) {
            for (String name : skill.split("/")) {
                if (name.isBlank()) {
                    continue;
                }
                Pattern p = term(name.strip());
                boolean known = p.matcher(evidence).find();
                for (Matcher m = p.matcher(output); m.find(); ) {
                    checked.set(m.start(), m.end());
                    if (!known) {
                        add(found, WarningType.SKILL, m.group());
                    }
                }
            }
        }

        // Công nghệ ngoài danh mục (Kafka, GitLab…): từ không dấu viết hoa ở giữa câu.
        String position = targetPosition == null ? "" : targetPosition;
        int prevEnd = 0;
        boolean prevIsName = false;
        for (Matcher m = TOKEN.matcher(output); m.find(); ) {
            String gap = output.substring(prevEnd, m.start());
            boolean sentenceStart = prevEnd == 0 || SENTENCE_END.matcher(gap).find();
            boolean partOfName = prevIsName && gap.equals(" ");
            boolean capital = Character.isUpperCase(output.codePointAt(m.start()));
            String word = m.group();
            if (!sentenceStart && !partOfName && !checked.get(m.start()) && PROPER_NAME.matcher(word).matches()
                    && !COMMON.contains(word) && !mentions(evidence, word) && !mentions(position, word)) {
                add(found, WarningType.SKILL, word);
            }
            prevIsName = capital && !sentenceStart;
            prevEnd = m.end();
        }

        Set<String> knownNumbers = NUMBER.matcher(evidence).results().map(r -> number(r.group())).collect(Collectors.toSet());
        for (Matcher m = NUMBER.matcher(output); m.find(); ) {
            if (!checked.get(m.start()) && !knownNumbers.contains(number(m.group()))) {
                add(found, WarningType.NUMBER, m.group());
            }
        }
        return List.copyOf(found.values());
    }

    /** text có nhắc tới kỹ năng này không; "HTML/CSS" tính là có khi có một trong hai. */
    static boolean mentions(String text, String skill) {
        for (String name : skill.split("/")) {
            if (!name.isBlank() && term(name.strip()).matcher(text).find()) {
                return true;
            }
        }
        return false;
    }

    private static void add(Map<String, Warning> found, WarningType type, String value) {
        found.putIfAbsent(type + value.toLowerCase(Locale.ROOT), new Warning(type, value));
    }

    /** Khớp nguyên từ (Java không khớp JavaScript); React, ReactJS và React.js là một. Tên ngắn như Go phân biệt hoa thường. */
    private static Pattern term(String name) {
        String base = name.replaceFirst("(?i)(?<=\\w)\\.?js$", "");
        int flags = base.length() <= 2 ? 0 : Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
        return Pattern.compile("(?<![\\p{L}\\d])" + Pattern.quote(base) + "(?:\\.?[jJ][sS])?(?![\\p{L}\\d+#])", flags);
    }

    private static String number(String raw) {
        return raw.replaceAll("\\s", "").replace(',', '.').replaceFirst("^0+(?=\\d)", "");
    }
}
