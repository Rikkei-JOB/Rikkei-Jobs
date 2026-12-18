package com.rikkei.jobs.learning.exception;

import org.springframework.http.HttpStatus;

/** Mã lỗi riêng của learning-service (ngoài các mã chung của common-core). */
public enum LearningErrorCode {
    EXTERNAL_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "Không kết nối được dịch vụ liên quan, vui lòng thử lại"),
    TARGET_NOT_SET(HttpStatus.NOT_FOUND, "Bạn chưa chọn mục tiêu nghề nghiệp"),
    ALREADY_ENROLLED(HttpStatus.CONFLICT, "Bạn đã ghi danh khoá học này"),
    LEARNING_PATH_ACTIVE(HttpStatus.CONFLICT, "Bạn đang có một lộ trình học đang chạy"),
    NO_LEARNING_STEPS(HttpStatus.CONFLICT, "Không có khoá học nào để lập lộ trình cho mục tiêu này"),
    LEARNING_PATH_NOT_FOUND(HttpStatus.NOT_FOUND, "Bạn chưa có lộ trình học");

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
