package com.rikkei.jobs.ai.exception;

import com.rikkei.jobs.common.dto.response.ErrorResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Bổ sung cho GlobalExceptionHandler của common-core: chỉ xử lý lỗi riêng của ai-service. */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class AiExceptionHandler {

    @ExceptionHandler(ExternalUnavailableException.class)
    public ResponseEntity<ErrorResponse> handleUnavailable(ExternalUnavailableException ex) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(ErrorResponse.of("EXTERNAL_UNAVAILABLE", ex.getMessage()));
    }

    @ExceptionHandler(AiBlockedException.class)
    public ResponseEntity<ErrorResponse> handleAiBlocked(AiBlockedException ex) {
        return ResponseEntity.status(ex.status()).body(ErrorResponse.of(ex.code(), ex.getMessage(), ex.errors()));
    }
}
