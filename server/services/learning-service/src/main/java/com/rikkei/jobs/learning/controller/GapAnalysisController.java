package com.rikkei.jobs.learning.controller;

import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.config.security.principle.Roles;
import com.rikkei.jobs.learning.dto.response.GapAnalysisResponse;
import com.rikkei.jobs.learning.service.GapAnalysisService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Qua gateway: GET /api/v1/learning/me/gap-analysis (DT-01). */
@Tag(name = "Phân tích khoảng thiếu năng lực")
@RestController
@RequiredArgsConstructor
public class GapAnalysisController {

    private final GapAnalysisService gapAnalysisService;

    @Operation(
            summary = "Phân tích khoảng thiếu năng lực của tôi",
            description = "Vai trò: CANDIDATE. So điểm đã xác minh với yêu cầu của mục tiêu đã lưu; "
                    + "nếu có jobId thì xem thử theo JD đó mà không đổi mục tiêu đã lưu. "
                    + "Chỉ trả các kỹ năng còn thiếu; mỗi lần gọi ghi lại snapshot kết quả.")
    @ApiResponse(responseCode = "200", description = "Kết quả phân tích khoảng thiếu")
    @ApiResponse(responseCode = "400", description = "BAD_REQUEST: jobId không phải UUID hợp lệ")
    @ApiResponse(responseCode = "401", description = "UNAUTHORIZED: thiếu hoặc sai token")
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: không phải ứng viên")
    @ApiResponse(responseCode = "404", description = "TARGET_NOT_SET: chưa chọn mục tiêu / NOT_FOUND: không tìm thấy JD hoặc vị trí")
    @ApiResponse(responseCode = "503", description = "EXTERNAL_UNAVAILABLE: không kết nối được dịch vụ liên quan")
    @GetMapping("/me/gap-analysis")
    @PreAuthorize(Roles.CANDIDATE)
    public GapAnalysisResponse analyze(
            @RequestParam(required = false) UUID jobId,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
            @AuthenticationPrincipal AuthPrincipal principal) {
        return gapAnalysisService.analyze(principal.getUserId(), authorization, jobId);
    }
}
