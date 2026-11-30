package com.rikkei.jobs.assessment.config;

import java.util.Map;

/** Lỗi quy tắc nghiệp vụ của phiếu đánh giá kèm chi tiết theo từng tiêu chí. */
public class EvaluationValidationException extends RuntimeException {

    private final transient Map<String, String> errors;

    public EvaluationValidationException(String message, Map<String, String> errors) {
        super(message);
        this.errors = errors;
    }

    public Map<String, String> getErrors() {
        return errors;
    }
}
