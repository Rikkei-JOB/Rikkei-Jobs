package com.rikkei.jobs.assessment.controller;

import com.rikkei.jobs.assessment.config.EvaluationLinkException;
import com.rikkei.jobs.assessment.config.EvaluationLinkRequestFilter;
import com.rikkei.jobs.assessment.service.EvaluationLinkService;
import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.dto.response.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class EvaluationLinkController {
    private final EvaluationLinkService links;

    public record IssueRequest(@NotBlank @Email @Size(max = 255) String mentorEmail,
                               @NotBlank @Size(max = 100) String lmsUserId,
                               @NotBlank @Size(max = 100) String batchId) {}

    public record RedeemRequest(@NotBlank @Size(max = 128) String token) {}

    @Operation(summary = "Cấp link đánh giá thực tập cho mentor từ lms-pm")
    @PostMapping("/integrations/pm/evaluation-links")
    public ResponseEntity<EvaluationLinkService.IssuedLink> issue(@Valid @RequestBody IssueRequest request,
            @RequestAttribute(name = EvaluationLinkRequestFilter.PM_SERVICE_AUTHORIZED, required = false) Boolean authorized) {
        if (!Boolean.TRUE.equals(authorized)) {
            throw new EvaluationLinkException(HttpStatus.UNAUTHORIZED, "INVALID_SERVICE_KEY", "Thiếu hoặc sai X-Service-Key");
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(links.issue(request.mentorEmail(), request.lmsUserId(), request.batchId()));
    }

    @Operation(summary = "Đổi link lấy phiên giới hạn cho đúng phiếu")
    @PostMapping("/evaluate/redeem")
    public ResponseEntity<EvaluationLinkService.RedeemedLink> redeem(@Valid @RequestBody RedeemRequest request,
            @AuthenticationPrincipal AuthPrincipal caller,
            @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        if (authorization != null && caller == null) {
            throw new EvaluationLinkException(HttpStatus.UNAUTHORIZED, "EVALUATION_EXISTING_SESSION_INVALID",
                    "Phiên đăng nhập hiện tại đã hết hạn");
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(links.redeem(request.token(), caller));
    }

    @ExceptionHandler(EvaluationLinkException.class)
    public ResponseEntity<ErrorResponse> evaluationLinkError(EvaluationLinkException ex) {
        return ResponseEntity.status(ex.status()).cacheControl(CacheControl.noStore())
                .body(ErrorResponse.of(ex.code(), ex.getMessage()));
    }
}
