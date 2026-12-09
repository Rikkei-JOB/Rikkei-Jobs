package com.rikkei.jobs.assessment.controller;

import com.rikkei.jobs.assessment.dto.response.SelfAssessmentTemplateResponse;
import com.rikkei.jobs.assessment.service.SelfAssessmentTemplateService;
import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.config.security.principle.Roles;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Qua gateway: {@code /api/v1/me/self-assessment/**} (DG-02). Tự đánh giá kỹ năng của ứng viên. */
@Tag(name = "Tự đánh giá kỹ năng")
@RestController
@RequestMapping("/me")
@RequiredArgsConstructor
public class SelfAssessmentController {

    private final SelfAssessmentTemplateService templateService;

    @Operation(
            summary = "Lấy khung tự đánh giá",
            description = "Vai trò: CANDIDATE. Chọn khung theo mã vị trí mục tiêu của ứng viên trong learning-service; "
                    + "không có mục tiêu hoặc không có khung khớp thì dùng khung mặc định. Kỹ năng trùng được gộp, "
                    + "kỹ năng không còn trong danh mục bị loại. nextAllowedAt rỗng khi được phép gửi ngay.")
    @ApiResponse(responseCode = "200", description = "Khung tự đánh giá kèm danh sách kỹ năng")
    @ApiResponse(responseCode = "401", description = "UNAUTHORIZED: thiếu hoặc sai token")
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: vai trò không được gọi API này")
    @ApiResponse(
            responseCode = "404",
            description = "NOT_FOUND: không có khung mặc định hoặc khung không còn kỹ năng khả dụng")
    @ApiResponse(
            responseCode = "503",
            description = "EXTERNAL_UNAVAILABLE: profile-service không phản hồi khi đọc danh mục kỹ năng")
    @GetMapping("/self-assessment/template")
    @PreAuthorize(Roles.CANDIDATE)
    public SelfAssessmentTemplateResponse getTemplate(
            @AuthenticationPrincipal AuthPrincipal principal,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        return templateService.getTemplate(principal, authorization);
    }
}
