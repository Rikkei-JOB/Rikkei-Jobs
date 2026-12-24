package com.rikkei.jobs.learning.controller;

import com.rikkei.jobs.common.config.security.principle.Roles;
import com.rikkei.jobs.learning.dto.response.TargetPositionResponse;
import com.rikkei.jobs.learning.service.TargetPositionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Qua gateway: GET /api/v1/target-positions (DT-01). */
@Tag(name = "Mục tiêu nghề nghiệp")
@RestController
@RequiredArgsConstructor
public class TargetPositionController {

    private final TargetPositionService targetPositionService;

    @Operation(
            summary = "Danh sách vị trí mục tiêu mẫu",
            description = "Vai trò: CANDIDATE. Trả danh sách các vị trí mục tiêu mẫu sắp xếp theo id tăng dần, "
                    + "kèm tổng số kỹ năng yêu cầu của từng vị trí.")
    @ApiResponse(responseCode = "200", description = "Danh sách vị trí mục tiêu mẫu")
    @ApiResponse(responseCode = "401", description = "UNAUTHORIZED: thiếu hoặc sai token")
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: không phải ứng viên")
    @GetMapping("/target-positions")
    @PreAuthorize(Roles.CANDIDATE)
    public List<TargetPositionResponse> positions() {
        return targetPositionService.positions();
    }
}
