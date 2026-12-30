package com.rikkei.jobs.assessment.controller;

import com.rikkei.jobs.assessment.dto.request.CancelEvaluationTaskRequest;
import com.rikkei.jobs.assessment.dto.request.OpenEvaluationTaskRequest;
import com.rikkei.jobs.assessment.dto.response.EvaluationCandidateResponse;
import com.rikkei.jobs.assessment.dto.response.EvaluationResponse;
import com.rikkei.jobs.assessment.dto.response.EvaluationTaskListResponse;
import com.rikkei.jobs.assessment.entity.EvaluationContext;
import com.rikkei.jobs.assessment.service.EvaluationTaskService;
import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.config.security.principle.Roles;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Qua gateway: {@code /api/v1/mentor/evaluation-tasks} và {@code /api/v1/evaluations/{id}/candidate} (DG-04). */
@Tag(name = "Việc cần đánh giá của mentor")
@RestController
@RequiredArgsConstructor
@PreAuthorize(Roles.MENTOR)
public class EvaluationTaskController {
    private final EvaluationTaskService tasks;

    @Operation(summary = "Danh sách người cần đánh giá",
            description = "Vai trò: MENTOR. INTERNSHIP trả thực tập sinh của các đợt mentor phụ trách (lọc tuỳ chọn theo "
                    + "batchId là mã đợt lms-pm). Yêu cầu INTERVIEW trả 403. "
                    + "Trạng thái TODO, DRAFT, SUBMITTED hoặc CANCELLED; remaining chỉ đếm TODO và DRAFT.")
    @GetMapping("/mentor/evaluation-tasks")
    public EvaluationTaskListResponse list(
            @RequestParam EvaluationContext context,
            @RequestParam(required = false) String batchId,
            @AuthenticationPrincipal AuthPrincipal mentor,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        return tasks.list(context, batchId, mentor, authorization);
    }

    @Operation(summary = "Mở phiếu của một người cần đánh giá",
            description = "Vai trò: MENTOR. Trả phiếu đã có hoặc tạo phiếu nháp. 404 khi việc không thuộc mentor; "
                    + "400 khi đợt chưa có mẫu mặc định mà request không có templateId; "
                    + "409 EVALUATION_CANCELLED khi việc đã hủy.")
    @PostMapping("/mentor/evaluation-tasks")
    public EvaluationResponse open(
            @Valid @RequestBody OpenEvaluationTaskRequest request,
            @AuthenticationPrincipal AuthPrincipal mentor,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        return tasks.open(request, mentor, authorization);
    }

    @Operation(summary = "Hủy đánh giá",
            description = "Vai trò: MENTOR. Hủy việc TODO (kể cả chưa có phiếu, chưa có mẫu) hoặc DRAFT, bắt buộc lý do. "
                    + "Phiếu nháp giữ nguyên nội dung để tra cứu. 403 khi lms-pm không còn phân công; "
                    + "404 khi việc không thuộc mentor; 409 khi phiếu đã gửi hoặc đã hủy.")
    @PostMapping("/mentor/evaluation-tasks/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(
            @Valid @RequestBody CancelEvaluationTaskRequest request,
            @AuthenticationPrincipal AuthPrincipal mentor,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        tasks.cancel(request, mentor, authorization);
    }

    @Operation(summary = "Tóm tắt người được đánh giá",
            description = "Vai trò: MENTOR. Chỉ với phiếu của chính mình: tên, kỹ năng đã xác thực, task thực tập đã nghiệm thu.")
    @GetMapping("/evaluations/{id}/candidate")
    public EvaluationCandidateResponse candidate(
            @PathVariable UUID id,
            @AuthenticationPrincipal AuthPrincipal mentor,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        return tasks.candidate(id, mentor, authorization);
    }
}
