package com.rikkei.jobs.ai.service;

import java.util.regex.Pattern;

/**
 * Che dữ liệu cá nhân trước khi gửi mô hình và trước khi ghi nhật ký: email → [EMAIL], số CCCD 12 chữ số → [ID],
 * số điện thoại Việt Nam (0…, 84…, +84…, cho phép dấu cách/chấm/gạch giữa các số) → [PHONE].
 * Thứ tự quan trọng: email trước (email có thể chứa số), CCCD trước số điện thoại (CCCD bắt đầu bằng 0 cũng dài hơn).
 */
public final class PiiMasker {

    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    private static final Pattern CITIZEN_ID = Pattern.compile("(?<!\\d)\\d{12}(?!\\d)");
    /** Di động 10 số (0 + 9) và cố định 11 số (0 + 10); đầu 84/+84 thay cho số 0. Số sau đầu số không được là 0. */
    private static final Pattern PHONE = Pattern.compile("(?<![\\w+])(?:\\+84|84|0)[ .-]?[1-9](?:[ .-]?\\d){8,9}(?!\\d)");

    private PiiMasker() {
    }

    public static String mask(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        String out = EMAIL.matcher(text).replaceAll("[EMAIL]");
        out = CITIZEN_ID.matcher(out).replaceAll("[ID]");
        return PHONE.matcher(out).replaceAll("[PHONE]");
    }
}
