package com.rikkei.jobs.assessment.config;

import org.springframework.http.HttpStatus;

public class EvaluationLinkException extends RuntimeException {
    private final HttpStatus status;
    private final String code;

    public EvaluationLinkException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }

    public static EvaluationLinkException unavailable() {
        return new EvaluationLinkException(HttpStatus.SERVICE_UNAVAILABLE, "EVALUATION_INTEGRATION_UNAVAILABLE",
                "Không kết nối được dịch vụ đánh giá. Vui lòng thử lại.");
    }
}
