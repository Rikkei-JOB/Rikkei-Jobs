package com.rikkei.jobs.ai.controller;

import com.rikkei.jobs.ai.dto.response.JobRecommendationResponse;
import com.rikkei.jobs.ai.service.JobRecommendationService;
import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.config.security.principle.Roles;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Qua gateway: GET /api/v1/me/job-recommendations (AI-01). */
@Tag(name = "Gợi ý việc làm (AI)")
@RestController
@RequiredArgsConstructor
public class JobRecommendationController {

    private final JobRecommendationService service;

    @Operation(
            summary = "Việc làm phù hợp với tôi",
            description = "Vai trò: CANDIDATE. JD APPROVED còn hạn, xếp theo điểm khớp giảm dần (DN-06). "
                    + "Top 5 có lời giải thích ≤ 60 từ do AI viết (aiGenerated=true); AI lỗi hoặc quá 10 giây thì "
                    + "dùng câu mặc định dựng từ dữ liệu khớp (aiGenerated=false). Lời giải thích được giữ 24 giờ, "
                    + "tính lại khi kỹ năng JD hoặc điểm đã xác thực đổi; refresh=true bỏ qua bản đã lưu.")
    @ApiResponse(responseCode = "200", description = "Danh sách gợi ý (có thể rỗng)")
    @ApiResponse(responseCode = "400", description = "BAD_REQUEST: limit ngoài 1..20")
    @ApiResponse(responseCode = "401", description = "UNAUTHORIZED: thiếu hoặc sai token")
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: không phải ứng viên")
    @ApiResponse(responseCode = "503", description = "EXTERNAL_UNAVAILABLE: không gọi được company-service")
    @GetMapping("/me/job-recommendations")
    @PreAuthorize(Roles.CANDIDATE)
    public List<JobRecommendationResponse> mine(
            @RequestParam(defaultValue = "10") int limit,
            @RequestParam(defaultValue = "false") boolean refresh,
            @Parameter(hidden = true) @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
            @AuthenticationPrincipal AuthPrincipal principal) {
        return service.recommend(principal.getUserId(), authorization, limit, refresh);
    }
}
