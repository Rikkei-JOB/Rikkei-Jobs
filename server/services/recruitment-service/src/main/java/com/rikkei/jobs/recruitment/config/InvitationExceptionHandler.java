package com.rikkei.jobs.recruitment.config;

import com.rikkei.jobs.common.dto.response.ErrorResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = {
    com.rikkei.jobs.recruitment.controller.InternalInvitationController.class,
    com.rikkei.jobs.recruitment.controller.CandidateInvitationController.class})
public class InvitationExceptionHandler {

    @ExceptionHandler(InvitationException.class)
    public ResponseEntity<ErrorResponse> invitation(InvitationException e) {
        return ResponseEntity.status(409).body(ErrorResponse.of(e.getCode().name(), e.getMessage()));
    }
}
