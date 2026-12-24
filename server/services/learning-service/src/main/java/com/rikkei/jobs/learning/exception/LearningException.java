package com.rikkei.jobs.learning.exception;

/** Ngoại lệ mang mã lỗi riêng của learning-service. */
public class LearningException extends RuntimeException {

    private final LearningErrorCode code;

    public LearningException(LearningErrorCode code) {
        super(code.defaultMessage());
        this.code = code;
    }

    public LearningException(LearningErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public LearningErrorCode getCode() {
        return code;
    }
}
