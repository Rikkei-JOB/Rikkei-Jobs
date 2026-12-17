package com.rikkei.jobs.ai.exception;

import org.springframework.http.HttpStatus;

/**
 * Tính năng AI không trả được câu trả lời. AiExceptionHandler trả {code, message} với status tương ứng:
 * AI tắt → 503 AI_DISABLED, hết lượt → 429 RATE_LIMITED, mô hình lỗi → 503 AI_UNAVAILABLE.
 */
public class AiBlockedException extends RuntimeException {

    public static final String DISABLED_MESSAGE = "AI đang tạm tắt, vui lòng thử lại sau.";

    private final HttpStatus status;
    private final String code;
    private final Object errors;

    public AiBlockedException(HttpStatus status, String code, String message) {
        this(status, code, message, null);
    }

    /** errors: chi tiết thêm trong body lỗi, ví dụ {resetAt} khi hết lượt. */
    public AiBlockedException(HttpStatus status, String code, String message, Object errors) {
        super(message);
        this.status = status;
        this.code = code;
        this.errors = errors;
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }

    public Object errors() {
        return errors;
    }
}
