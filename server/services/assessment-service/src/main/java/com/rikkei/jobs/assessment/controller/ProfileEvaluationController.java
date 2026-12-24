package com.rikkei.jobs.assessment.controller;

import com.rikkei.jobs.assessment.dto.response.ProfileEvaluationResponse;
import com.rikkei.jobs.assessment.service.EvaluationService;
import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Phiếu đánh giá đã gửi hiển thị trong hồ sơ ứng viên (DG-01). */
@Tag(name = "Phiếu đánh giá trong hồ sơ")
@RestController
@RequestMapping("/profiles")
@RequiredArgsConstructor
public class ProfileEvaluationController {

    private final EvaluationService evaluationService;

    @Operation(
            summary = "Danh sách phiếu đánh giá đã gửi của ứng viên",
            description = "Vai trò: CANDIDATE, HR, STAFF, ADMIN. Chỉ trả phiếu SUBMITTED, mới nhất trước. "
                    + "Ứng viên xem được phiếu của chính mình; HR chỉ xem được khi hồ sơ ứng viên đang PUBLIC "
                    + "(không thì 404); STAFF và ADMIN xem được mọi ứng viên. Chưa có phiếu thì trả mảng rỗng.")
    @ApiResponse(responseCode = "200", description = "Danh sách phiếu đánh giá kèm điểm theo tiêu chí")
    @ApiResponse(responseCode = "401", description = "UNAUTHORIZED: thiếu hoặc sai token")
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: vai trò không được gọi API này")
    @ApiResponse(
            responseCode = "404",
            description = "NOT_FOUND: không có quyền xem hồ sơ này (xem người khác hoặc HR với hồ sơ không công khai)")
    @ApiResponse(
            responseCode = "503",
            description = "EXTERNAL_UNAVAILABLE: profile-service không phản hồi khi kiểm tra hồ sơ công khai")
    @GetMapping("/{userId}/evaluations")
    @PreAuthorize("hasAnyRole('CANDIDATE','HR','STAFF','ADMIN')")
    public List<ProfileEvaluationResponse> listEvaluations(
            @PathVariable UUID userId,
            @AuthenticationPrincipal AuthPrincipal principal,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        return evaluationService.listProfileEvaluations(userId, principal, authorization);
    }
}
