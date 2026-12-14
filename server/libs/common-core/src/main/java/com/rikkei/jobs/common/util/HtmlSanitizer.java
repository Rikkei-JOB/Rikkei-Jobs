package com.rikkei.jobs.common.util;

import org.owasp.html.HtmlPolicyBuilder;
import org.owasp.html.PolicyFactory;

/**
 * Bộ lọc HTML dùng chung (lớp tĩnh, không phải Spring bean).
 * Chỉ giữ các thẻ an toàn tối thiểu của editor: p, br, strong, em, ul, ol, li, a.
 */
public final class HtmlSanitizer {

    private static final PolicyFactory POLICY = new HtmlPolicyBuilder()
            .allowElements("p", "br", "strong", "em", "ul", "ol", "li", "a")
            .allowUrlProtocols("http", "https", "mailto")
            .allowAttributes("href").onElements("a")
            .requireRelsOnLinks("noopener", "noreferrer")
            .skipRelsOnLinks("nofollow")
            .toFactory();

    private HtmlSanitizer() {
    }

    /**
     * Sau khi bỏ khoảng trắng đầu, chuỗi bắt đầu bằng '<' rồi một chữ cái, '!' hoặc '/'.
     * Quy tắc này phải giống hệt hàm isRichHtml phía web.
     */
    public static boolean looksLikeHtml(String value) {
        if (value == null) {
            return false;
        }
        int i = 0;
        int n = value.length();
        while (i < n && Character.isWhitespace(value.charAt(i))) {
            i++;
        }
        if (i + 1 >= n || value.charAt(i) != '<') {
            return false;
        }
        char c = value.charAt(i + 1);
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || c == '!' || c == '/';
    }

    /** Lọc HTML; văn bản thuần (không giống HTML) được trả nguyên. */
    public static String sanitize(String value) {
        if (value == null) {
            return null;
        }
        if (!looksLikeHtml(value)) {
            return value;
        }
        return POLICY.sanitize(value);
    }
}
