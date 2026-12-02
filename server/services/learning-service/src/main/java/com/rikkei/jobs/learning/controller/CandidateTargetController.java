package com.rikkei.jobs.learning.controller;

import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.config.security.principle.Roles;
import com.rikkei.jobs.learning.dto.request.SetTargetRequest;
import com.rikkei.jobs.learning.dto.response.TargetResponse;
import com.rikkei.jobs.learning.service.CandidateTargetService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Qua gateway: PUT và GET /api/v1/me/target (DT-01). */
@Tag(name = "Mục tiêu nghề nghiệp")
@RestController
@RequiredArgsConstructor
public class CandidateTargetController {

    private final CandidateTargetService candidateTargetService;

    @Operation(
            summary = "Đặt mục tiêu nghề nghiệp của tôi",
            description = "Vai trò: CANDIDATE. Chọn một vị trí mục tiêu mẫu (positionId) hoặc một JD (jobId) làm mục tiêu, "
                    + "ghi đè mục tiêu đã lưu trước đó.")
    @ApiResponse(responseCode = "200", description = "Mục tiêu nghề nghiệp đã lưu")
    @ApiResponse(responseCode = "400", description = "VALIDATION_ERROR / BAD_REQUEST: dữ liệu đầu vào không hợp lệ")
    @ApiResponse(responseCode = "401", description = "UNAUTHORIZED: thiếu hoặc sai token")
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: không phải ứng viên")
    @ApiResponse(responseCode = "404", description = "NOT_FOUND: không tìm thấy vị trí mục tiêu hoặc JD")
    @ApiResponse(responseCode = "503", description = "EXTERNAL_UNAVAILABLE: không kết nối được company-service")
    @PutMapping("/me/target")
    @PreAuthorize(Roles.CANDIDATE)
    public TargetResponse setTarget(
            @Valid @RequestBody SetTargetRequest request,
            @AuthenticationPrincipal AuthPrincipal principal) {
        return candidateTargetService.setTarget(principal.getUserId(), request);
    }

    @Operation(
            summary = "Xem mục tiêu nghề nghiệp hiện tại của tôi",
            description = "Vai trò: CANDIDATE. Trả về mục tiêu nghề nghiệp đã chọn; "
                    + "nếu JD đã chọn không còn khả dụng thì trường name có giá trị null.")
    @ApiResponse(responseCode = "200", description = "Mục tiêu nghề nghiệp hiện tại")
    @ApiResponse(responseCode = "401", description = "UNAUTHORIZED: thiếu hoặc sai token")
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: không phải ứng viên")
    @ApiResponse(responseCode = "404", description = "TARGET_NOT_SET: chưa chọn mục tiêu nghề nghiệp")
    @ApiResponse(responseCode = "503", description = "EXTERNAL_UNAVAILABLE: không kết nối được company-service")
    @GetMapping("/me/target")
    @PreAuthorize(Roles.CANDIDATE)
    public TargetResponse currentTarget(@AuthenticationPrincipal AuthPrincipal principal) {
        return candidateTargetService.currentTarget(principal.getUserId());
    }
}
