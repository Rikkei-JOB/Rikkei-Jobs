package com.rikkei.jobs.learning.controller;

import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.config.security.principle.Roles;
import com.rikkei.jobs.learning.dto.response.LearningPathHistoryResponse;
import com.rikkei.jobs.learning.dto.response.LearningPathResponse;
import com.rikkei.jobs.learning.service.LearningPathService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Qua gateway: /api/v1/me/learning-path (DT-03). */
@Tag(name = "Lộ trình học")
@RestController
@RequiredArgsConstructor
public class LearningPathController {

    private final LearningPathService learningPathService;

    @Operation(
            summary = "Tạo lộ trình học từ khoảng thiếu năng lực",
            description = "Vai trò: CANDIDATE. Phân tích khoảng thiếu theo mục tiêu hiện tại, chọn và sắp các khoá học "
                    + "LMS khớp bậc rồi lưu thành lộ trình ACTIVE; mỗi ứng viên chỉ có một lộ trình ACTIVE.")
    @ApiResponse(responseCode = "201", description = "Tạo lộ trình thành công")
    @ApiResponse(responseCode = "401", description = "UNAUTHORIZED: thiếu hoặc sai token")
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: không phải ứng viên")
    @ApiResponse(responseCode = "404", description = "TARGET_NOT_SET: ứng viên chưa chọn mục tiêu")
    @ApiResponse(responseCode = "409",
            description = "LEARNING_PATH_ACTIVE: đã có lộ trình đang chạy; NO_LEARNING_STEPS: không có khoá học nào để lập lộ trình")
    @ApiResponse(responseCode = "503", description = "EXTERNAL_UNAVAILABLE: không kết nối được LMS, profile-service hoặc identity-service")
    @PostMapping("/me/learning-path")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(Roles.CANDIDATE)
    public LearningPathResponse create(
            @AuthenticationPrincipal AuthPrincipal principal,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        return learningPathService.create(principal.getUserId(), authorization);
    }

    @Operation(
            summary = "Xem lộ trình học hiện tại",
            description = "Vai trò: CANDIDATE. Đồng bộ ghi danh với LMS (nếu lỗi vẫn trả 200 với synced=false), cập nhật "
                    + "trạng thái từng bước rồi trả lộ trình ACTIVE kèm tiến độ, mức sẵn sàng hiện tại, radar và kỹ năng "
                    + "chưa có khoá học. Khi không lấy được số liệu từ profile-service thì readiness.current và radar là null.")
    @ApiResponse(responseCode = "200", description = "Lộ trình ACTIVE của ứng viên")
    @ApiResponse(responseCode = "401", description = "UNAUTHORIZED: thiếu hoặc sai token")
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: không phải ứng viên")
    @ApiResponse(responseCode = "404", description = "LEARNING_PATH_NOT_FOUND: ứng viên chưa có lộ trình đang chạy")
    @GetMapping("/me/learning-path")
    @PreAuthorize(Roles.CANDIDATE)
    public LearningPathResponse get(
            @AuthenticationPrincipal AuthPrincipal principal,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        return learningPathService.get(principal.getUserId(), authorization);
    }

    @Operation(
            summary = "Xem lịch sử lộ trình học",
            description = "Vai trò: CANDIDATE. Trả các lộ trình đã lưu trữ của chính ứng viên (tối đa 50), mới lưu trữ "
                    + "nhất trước; mỗi mục có mục tiêu, thời điểm tạo và lưu trữ, mức sẵn sàng lúc bắt đầu và tiến độ, "
                    + "không kèm radar và danh sách bước. Lộ trình ACTIVE không nằm trong lịch sử.")
    @ApiResponse(responseCode = "200", description = "Danh sách lộ trình đã lưu trữ (có thể rỗng)")
    @ApiResponse(responseCode = "401", description = "UNAUTHORIZED: thiếu hoặc sai token")
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: không phải ứng viên")
    @GetMapping("/me/learning-path/history")
    @PreAuthorize(Roles.CANDIDATE)
    public LearningPathHistoryResponse history(@AuthenticationPrincipal AuthPrincipal principal) {
        return learningPathService.history(principal.getUserId());
    }
}
