package com.rikkei.jobs.learning.controller;

import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.config.security.principle.Roles;
import com.rikkei.jobs.learning.dto.request.EnrollRequest;
import com.rikkei.jobs.learning.dto.response.EnrollmentResponse;
import com.rikkei.jobs.learning.service.EnrollmentRefreshService;
import com.rikkei.jobs.learning.service.EnrollmentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Qua gateway: /api/v1/me/enrollments (DT-02). */
@Tag(name = "Ghi danh khoá học bổ sung")
@RestController
@RequiredArgsConstructor
public class EnrollmentController {

    private final EnrollmentService enrollmentService;
    private final EnrollmentRefreshService refreshService;

    @Operation(
            summary = "Ghi danh một khoá học bổ sung",
            description = "Vai trò: CANDIDATE. Ghi danh khoá học LMS gắn với một kỹ năng còn thiếu; "
                    + "cặp (lmsCourseId, skillId) phải có trong bảng ánh xạ kỹ năng - khoá học.")
    @ApiResponse(responseCode = "201", description = "Ghi danh thành công")
    @ApiResponse(responseCode = "400", description = "VALIDATION_ERROR / BAD_REQUEST: dữ liệu đầu vào không hợp lệ")
    @ApiResponse(responseCode = "401", description = "UNAUTHORIZED: thiếu hoặc sai token")
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: không phải ứng viên")
    @ApiResponse(responseCode = "404", description = "NOT_FOUND: khoá học không phù hợp với kỹ năng hoặc không có trên LMS")
    @ApiResponse(responseCode = "409", description = "ALREADY_ENROLLED: đã ghi danh khoá học này")
    @ApiResponse(responseCode = "503", description = "EXTERNAL_UNAVAILABLE: không kết nối được LMS hoặc identity-service")
    @PostMapping("/me/enrollments")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(Roles.CANDIDATE)
    public EnrollmentResponse enroll(
            @Valid @RequestBody EnrollRequest request,
            @AuthenticationPrincipal AuthPrincipal principal) {
        return enrollmentService.enroll(principal.getUserId(), request);
    }

    @Operation(
            summary = "Danh sách khoá học tôi đã ghi danh",
            description = "Vai trò: CANDIDATE. Trả về các ghi danh của tôi, mới nhất trước; "
                    + "khi LMS không phản hồi thì tên khoá học lấy từ dữ liệu dự phòng.")
    @ApiResponse(responseCode = "200", description = "Danh sách ghi danh (có thể rỗng)")
    @ApiResponse(responseCode = "401", description = "UNAUTHORIZED: thiếu hoặc sai token")
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: không phải ứng viên")
    @GetMapping("/me/enrollments")
    @PreAuthorize(Roles.CANDIDATE)
    public List<EnrollmentResponse> list(@AuthenticationPrincipal AuthPrincipal principal) {
        return enrollmentService.list(principal.getUserId());
    }

    @Operation(
            summary = "Làm mới tiến độ khoá học của tôi từ LMS",
            description = "Vai trò: CANDIDATE. Đồng bộ tiến độ các ghi danh đang mở từ LMS; khi khoá hoàn thành "
                    + "có điểm hợp lệ thì ghi bằng chứng sang profile-service (ghi bù nếu lần trước lỗi).")
    @ApiResponse(responseCode = "200", description = "Danh sách ghi danh sau khi làm mới (có thể rỗng)")
    @ApiResponse(responseCode = "401", description = "UNAUTHORIZED: thiếu hoặc sai token")
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: không phải ứng viên")
    @ApiResponse(responseCode = "404", description = "NOT_FOUND: tài khoản chưa liên kết LMS")
    @ApiResponse(responseCode = "503", description = "EXTERNAL_UNAVAILABLE: không kết nối được LMS hoặc identity-service")
    @PostMapping("/me/enrollments/refresh")
    @PreAuthorize(Roles.CANDIDATE)
    public List<EnrollmentResponse> refresh(@AuthenticationPrincipal AuthPrincipal principal) {
        return refreshService.refresh(principal.getUserId());
    }
}
