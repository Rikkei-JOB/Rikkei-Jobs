package com.rikkei.jobs.learning.exception;

import org.springframework.http.HttpStatus;

/** Mã lỗi riêng của learning-service (ngoài các mã chung của common-core). */
public enum LearningErrorCode {
    EXTERNAL_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "Không kết nối được dịch vụ liên quan, vui lòng thử lại");

    private final HttpStatus status;
    private final String defaultMessage;

    LearningErrorCode(HttpStatus status, String defaultMessage) {
        this.status = status;
        this.defaultMessage = defaultMessage;
    }

    public HttpStatus status() {
        return status;
    }

    public String defaultMessage() {
        return defaultMessage;
    }
}
