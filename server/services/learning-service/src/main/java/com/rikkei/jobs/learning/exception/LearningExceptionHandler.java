package com.rikkei.jobs.learning.exception;

import com.rikkei.jobs.common.dto.response.ErrorResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Bổ sung cho GlobalExceptionHandler của common-core: chỉ xử lý lỗi có mã riêng của learning-service. */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class LearningExceptionHandler {

    @ExceptionHandler(LearningException.class)
    public ResponseEntity<ErrorResponse> handleLearningException(LearningException ex) {
        return ResponseEntity.status(ex.getCode().status())
                .body(ErrorResponse.of(ex.getCode().name(), ex.getMessage()));
    }
}
