package com.rikkei.jobs.common.util;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Quy tắc đếm độ dài cho trường rich text: tính theo chữ người dùng thấy (bỏ thẻ)
 * và một trần cứng cho chuỗi HTML thô. Lớp tĩnh, không phải Spring bean.
 */
public final class RichTextRules {

    /** Trần cứng cho chuỗi HTML thô (tính theo char). */
    public static final int MAX_RAW_LENGTH = 50_000;

    private static final Pattern BLOCK_END = Pattern.compile("(?i)</p\\s*>|</li\\s*>|<br\\s*/?>");
    private static final Pattern ANY_TAG = Pattern.compile("<[^>]*>");
    private static final Pattern ENTITY = Pattern.compile("&(#\\d{1,7}|amp|lt|gt|quot|nbsp);");
    private static final Pattern BLANK_LINES = Pattern.compile("\\n(?:[ \\t]*\\n){2,}");

    private RichTextRules() {
    }

    /** Đổi giá trị rich text thành văn bản thuần; không phải HTML thì chỉ cắt khoảng trắng đầu/cuối. */
    public static String toPlainText(String value) {
        if (value == null) {
            return "";
        }
        if (!HtmlSanitizer.looksLikeHtml(value)) {
            return jsTrim(value);
        }
        String text = BLOCK_END.matcher(value).replaceAll("\n");
        text = ANY_TAG.matcher(text).replaceAll("");
        text = decodeEntities(text);
        text = BLANK_LINES.matcher(text).replaceAll("\n\n");
        return jsTrim(text);
    }

    /**
     * Cắt khoảng trắng đầu/cuối theo tập \s của JavaScript để khớp trim() phía web. String.strip() của Java
     * KHÔNG cắt U+00A0, U+2007, U+202F, U+FEFF... nên nếu dùng nó thì đếm độ dài sẽ lệch với web khi ghi chú
     * có nbsp ở đầu/cuối.
     */
    private static String jsTrim(String value) {
        int start = 0;
        int end = value.length();
        while (start < end && HtmlSanitizer.isJsWhitespace(value.charAt(start))) {
            start++;
        }
        while (end > start && HtmlSanitizer.isJsWhitespace(value.charAt(end - 1))) {
            end--;
        }
        return value.substring(start, end);
    }

    /** Độ dài văn bản thuần, đếm theo code point. */
    public static int plainTextLength(String value) {
        String plain = toPlainText(value);
        return plain.codePointCount(0, plain.length());
    }

    /** Hợp lệ khi HTML thô không vượt trần và văn bản thuần không vượt giới hạn. */
    public static boolean withinLimits(String value, int maxPlainLength) {
        if (value == null || value.isEmpty()) {
            return true;
        }
        return value.length() <= MAX_RAW_LENGTH && plainTextLength(value) <= maxPlainLength;
    }

    private static String decodeEntities(String text) {
        Matcher m = ENTITY.matcher(text);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String name = m.group(1);
            String rep;
            switch (name) {
                case "amp" -> rep = "&";
                case "lt" -> rep = "<";
                case "gt" -> rep = ">";
                case "quot" -> rep = "\"";
                case "nbsp" -> rep = " ";
                default -> {
                    int cp = Integer.parseInt(name.substring(1));
                    rep = Character.isValidCodePoint(cp) ? new String(Character.toChars(cp)) : m.group();
                }
            }
            m.appendReplacement(sb, Matcher.quoteReplacement(rep));
        }
        m.appendTail(sb);
        return sb.toString();
    }
}
