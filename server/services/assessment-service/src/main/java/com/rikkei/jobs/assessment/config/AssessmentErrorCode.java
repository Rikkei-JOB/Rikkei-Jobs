package com.rikkei.jobs.assessment.config;

import org.springframework.http.HttpStatus;

/** Mã lỗi riêng của assessment-service (ngoài các mã chung của common-core). */
public enum AssessmentErrorCode {
    EXTERNAL_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE),
    SELF_ASSESSMENT_TOO_SOON(HttpStatus.CONFLICT);

    private final HttpStatus status;

    AssessmentErrorCode(HttpStatus status) {
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }
}
