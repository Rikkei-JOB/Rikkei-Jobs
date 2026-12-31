package com.rikkei.jobs.assessment.controller;

import com.rikkei.jobs.assessment.dto.request.CreateEvaluationRequest;
import com.rikkei.jobs.assessment.dto.request.UpdateEvaluationRequest;
import com.rikkei.jobs.assessment.dto.response.EvaluationResponse;
import com.rikkei.jobs.assessment.service.EvaluationService;
import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.config.security.principle.Roles;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Qua gateway: {@code /api/v1/evaluations/**} (DG-01).
 * Mentor tạo nháp, cập nhật nháp (DRAFT) và xem chi tiết phiếu đánh giá.
 */
@Tag(name = "Phiếu đánh giá")
@RestController
@RequestMapping("/evaluations")
@RequiredArgsConstructor
public class EvaluationController {

    private final EvaluationService evaluationService;

    @Operation(
            summary = "Tạo phiếu đánh giá nháp",
            description = "Vai trò: MENTOR. Tạo phiếu đánh giá thực tập ở trạng thái DRAFT; mentorId lấy từ JWT của người gọi, "
                    + "không nhận từ request. Danh sách điểm từng tiêu chí là tuỳ chọn khi lưu nháp.")
    @ApiResponse(responseCode = "201", description = "Phiếu đánh giá nháp vừa tạo")
    @ApiResponse(
            responseCode = "400",
            description = "VALIDATION_ERROR: dữ liệu đầu vào không hợp lệ (errors theo trường); "
                    + "BAD_REQUEST: bối cảnh lệch mẫu phiếu, tiêu chí không thuộc mẫu phiếu hoặc dữ liệu sai định dạng")
    @ApiResponse(responseCode = "401", description = "UNAUTHORIZED: thiếu hoặc sai token")
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: vai trò không được gọi API này")
    @ApiResponse(responseCode = "404", description = "NOT_FOUND: không tìm thấy mẫu phiếu")
    @PostMapping
    @PreAuthorize(Roles.MENTOR)
    public ResponseEntity<EvaluationResponse> createEvaluation(
            @Valid @RequestBody CreateEvaluationRequest request,
            @AuthenticationPrincipal AuthPrincipal principal) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(evaluationService.create(request, principal));
    }

    @Operation(
            summary = "Cập nhật phiếu đánh giá nháp",
            description = "Vai trò: MENTOR. Sửa phiếu đánh giá khi đang ở trạng thái DRAFT và chỉ phiếu do chính "
                    + "mình tạo (phiếu của mentor khác trả 404 như khi không tồn tại). Thay toàn bộ danh sách điểm "
                    + "theo tiêu chí và nhận xét chung.")
    @ApiResponse(responseCode = "200", description = "Phiếu đánh giá sau khi cập nhật")
    @ApiResponse(
            responseCode = "400",
            description = "VALIDATION_ERROR: dữ liệu đầu vào không hợp lệ (errors theo trường); "
                    + "BAD_REQUEST: tiêu chí không thuộc mẫu phiếu, tiêu chí trùng lặp hoặc id sai định dạng")
    @ApiResponse(responseCode = "401", description = "UNAUTHORIZED: thiếu hoặc sai token")
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: vai trò không được gọi API này")
    @ApiResponse(
            responseCode = "404",
            description = "NOT_FOUND: không tìm thấy phiếu đánh giá hoặc phiếu không thuộc mentor đang gọi")
    @ApiResponse(responseCode = "409", description = "CONFLICT: phiếu đã gửi; EVALUATION_CANCELLED: phiếu đã hủy")
    @PutMapping("/{id}")
    @PreAuthorize(Roles.MENTOR)
    public EvaluationResponse updateEvaluation(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateEvaluationRequest request,
            @AuthenticationPrincipal AuthPrincipal principal) {
        return evaluationService.update(id, request, principal);
    }

    @Operation(
            summary = "Hủy bản nháp",
            description = "Vai trò: MENTOR. Xóa phiếu thực tập DRAFT của chính mình cùng toàn bộ điểm và nhận xét; "
                    + "việc đánh giá trở về TODO, phân công và hạn giữ nguyên.")
    @ApiResponse(responseCode = "204", description = "Đã xóa phiếu nháp")
    @ApiResponse(responseCode = "401", description = "UNAUTHORIZED: thiếu hoặc sai token")
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: sai vai trò; EVALUATION_ASSIGNMENT_MISMATCH: không còn phân công")
    @ApiResponse(
            responseCode = "404",
            description = "NOT_FOUND: không tìm thấy phiếu đánh giá hoặc phiếu không thuộc mentor đang gọi")
    @ApiResponse(responseCode = "409", description = "CONFLICT: phiếu đã gửi; EVALUATION_CANCELLED: phiếu đã hủy")
    @DeleteMapping("/{id}")
    @PreAuthorize(Roles.MENTOR)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void discardDraft(@PathVariable UUID id, @AuthenticationPrincipal AuthPrincipal principal) {
        evaluationService.discardDraft(id, principal);
    }

    @Operation(
            summary = "Gửi phiếu đánh giá",
            description = "Vai trò: MENTOR. Chốt phiếu DRAFT của chính mình thành SUBMITTED, yêu cầu đủ điểm mọi tiêu chí "
                    + "của mẫu phiếu, rồi ghi bằng chứng kỹ năng sang profile-service (tính lại điểm kỹ năng). "
                    + "Nếu profile-service lỗi thì phiếu vẫn là DRAFT và có thể gửi lại.")
    @ApiResponse(responseCode = "200", description = "Phiếu đánh giá sau khi gửi (status SUBMITTED)")
    @ApiResponse(
            responseCode = "400",
            description = "VALIDATION_ERROR: thiếu điểm của một hoặc nhiều tiêu chí (errors theo tiêu chí)")
    @ApiResponse(responseCode = "401", description = "UNAUTHORIZED: thiếu hoặc sai token")
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: vai trò không được gọi API này")
    @ApiResponse(
            responseCode = "404",
            description = "NOT_FOUND: không tìm thấy phiếu đánh giá hoặc phiếu không thuộc mentor đang gọi")
    @ApiResponse(responseCode = "409", description = "CONFLICT: phiếu đã gửi; EVALUATION_CANCELLED: phiếu đã hủy")
    @ApiResponse(
            responseCode = "503",
            description = "EXTERNAL_UNAVAILABLE: profile-service không phản hồi, phiếu vẫn là DRAFT")
    @PostMapping("/{id}/submit")
    @PreAuthorize(Roles.MENTOR)
    public EvaluationResponse submitEvaluation(
            @PathVariable UUID id,
            @AuthenticationPrincipal AuthPrincipal principal,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        return evaluationService.submit(id, principal, authorization);
    }

    @Operation(
            summary = "Xem chi tiết phiếu đánh giá",
            description = "Vai trò: MENTOR, STAFF, ADMIN. MENTOR chỉ xem được phiếu thực tập do chính mình tạo "
                    + "(phiếu của mentor khác trả 404 như khi không tồn tại); STAFF và ADMIN xem được mọi phiếu.")
    @ApiResponse(responseCode = "200", description = "Chi tiết phiếu đánh giá kèm điểm theo tiêu chí")
    @ApiResponse(responseCode = "400", description = "BAD_REQUEST: id không đúng định dạng UUID")
    @ApiResponse(responseCode = "401", description = "UNAUTHORIZED: thiếu hoặc sai token")
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: vai trò không được gọi API này")
    @ApiResponse(
            responseCode = "404",
            description = "NOT_FOUND: không tìm thấy phiếu đánh giá hoặc phiếu không thuộc mentor đang gọi")
    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('MENTOR','STAFF','ADMIN')")
    public EvaluationResponse getEvaluation(
            @PathVariable UUID id,
            @AuthenticationPrincipal AuthPrincipal principal) {
        return evaluationService.get(id, principal);
    }
}
