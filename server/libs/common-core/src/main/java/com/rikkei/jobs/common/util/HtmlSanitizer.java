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
     * Quy tắc này phải giống hệt hàm isRichHtml phía web (regex {@code /^\s*<[A-Za-z!/]/}).
     */
    public static boolean looksLikeHtml(String value) {
        if (value == null) {
            return false;
        }
        int i = 0;
        int n = value.length();
        while (i < n && isJsWhitespace(value.charAt(i))) {
            i++;
        }
        if (i + 1 >= n || value.charAt(i) != '<') {
            return false;
        }
        char c = value.charAt(i + 1);
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || c == '!' || c == '/';
    }

    /**
     * Khớp ĐÚNG tập ký tự \s của JavaScript, để looksLikeHtml giống isRichHtml phía web.
     * Quan trọng về bảo mật: {@code Character.isWhitespace} của Java KHÔNG coi các khoảng trắng
     * U+00A0, U+2007, U+202F, U+FEFF... là whitespace, trong khi \s của JS thì có. Nếu backend bỏ sót
     * chúng, chuỗi như " &lt;img onerror=...&gt;" sẽ bị coi là văn bản thuần và lưu nguyên vào DB
     * (stored XSS cho email/export/client khác), dù web vẫn chặn được nhờ DOMPurify.
     */
    private static boolean isJsWhitespace(char c) {
        switch (c) {
            case ' ':
            case '\t':
            case '\n':
            case '\u000B':
            case '\f':
            case '\r':
            case ' ':
            case ' ':
            case ' ':
            case ' ':
            case ' ':
            case ' ':
            case '　':
            case '﻿':
                return true;
            default:
                return c >= ' ' && c <= ' ';
        }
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
