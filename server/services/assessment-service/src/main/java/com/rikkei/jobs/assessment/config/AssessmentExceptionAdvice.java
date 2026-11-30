package com.rikkei.jobs.assessment.config;

import com.rikkei.jobs.common.dto.response.ErrorResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Bổ sung cho GlobalExceptionHandler của common-core: chỉ xử lý lỗi riêng của assessment-service. */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class AssessmentExceptionAdvice {

    @ExceptionHandler(ExternalUnavailableException.class)
    public ResponseEntity<ErrorResponse> handleExternalUnavailable(ExternalUnavailableException ex) {
        AssessmentErrorCode code = AssessmentErrorCode.EXTERNAL_UNAVAILABLE;
        return ResponseEntity.status(code.status()).body(ErrorResponse.of(code.name(), ex.getMessage()));
    }

    @ExceptionHandler(EvaluationValidationException.class)
    public ResponseEntity<ErrorResponse> handleValidation(EvaluationValidationException ex) {
        return ResponseEntity.badRequest()
                .body(ErrorResponse.of("VALIDATION_ERROR", ex.getMessage(), ex.getErrors()));
    }
}
