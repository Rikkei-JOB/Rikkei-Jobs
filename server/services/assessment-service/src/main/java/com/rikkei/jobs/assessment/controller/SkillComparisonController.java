package com.rikkei.jobs.assessment.controller;

import com.rikkei.jobs.assessment.dto.response.SkillComparisonItem;
import com.rikkei.jobs.assessment.service.SkillComparisonService;
import com.rikkei.jobs.common.config.security.principle.Roles;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Qua gateway: {@code /api/v1/me/skill-comparison} (DG-02). So sánh điểm tự đánh giá với điểm đo thực tế. */
@Tag(name = "So sánh tự đánh giá")
@RestController
@RequestMapping("/me")
@RequiredArgsConstructor
public class SkillComparisonController {

    private final SkillComparisonService skillComparisonService;

    @Operation(
            summary = "So sánh điểm tự đánh giá với điểm đo",
            description = "Vai trò: CANDIDATE. Đọc điểm kỹ năng của chính ứng viên từ profile-service và trả danh sách "
                    + "các kỹ năng đã có điểm tự đánh giá (từ DG-02 hoặc tự khai HS-02), kèm điểm đo đã xác minh, "
                    + "độ lệch gap = self - measured và nhãn OVER/UNDER/MATCH. Chủ sở hữu luôn lấy từ JWT.")
    @ApiResponse(responseCode = "200", description = "Danh sách các dòng so sánh kỹ năng (rỗng nếu chưa có kỹ năng tự chấm)")
    @ApiResponse(responseCode = "401", description = "UNAUTHORIZED: thiếu hoặc sai token")
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: vai trò không được gọi API này")
    @ApiResponse(
            responseCode = "503",
            description = "EXTERNAL_UNAVAILABLE: profile-service không phản hồi hoặc trả dữ liệu lỗi")
    @GetMapping("/skill-comparison")
    @PreAuthorize(Roles.CANDIDATE)
    public List<SkillComparisonItem> compareSkills(
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        return skillComparisonService.compare(authorization);
    }
}
