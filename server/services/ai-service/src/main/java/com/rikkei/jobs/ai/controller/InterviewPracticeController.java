package com.rikkei.jobs.ai.controller;

import com.rikkei.jobs.ai.dto.request.PracticeAnswerRequest;
import com.rikkei.jobs.ai.dto.request.StartPracticeRequest;
import com.rikkei.jobs.ai.dto.response.PracticeQuestionResponse;
import com.rikkei.jobs.ai.dto.response.PracticeResponse;
import com.rikkei.jobs.ai.service.InterviewPracticeService;
import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.config.security.principle.Roles;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Qua gateway: /api/v1/me/interview-practices/** (AI-03). */
@Tag(name = "AI luyện phỏng vấn")
@RestController
@RequestMapping("/me/interview-practices")
@RequiredArgsConstructor
@PreAuthorize(Roles.CANDIDATE)
public class InterviewPracticeController {

    private final InterviewPracticeService service;

    @Operation(
            summary = "Bắt đầu luyện phỏng vấn theo JD",
            description = "Vai trò: CANDIDATE. AI sinh 5 câu (3 TECH theo kỹ năng JD, 2 BEHAVIOR) từ JD và điểm kỹ năng "
                    + "của ứng viên. Mô hình trả sai JSON thì hỏi lại 1 lần. Đang có phiên dở với JD này thì trả lại phiên đó.")
    @ApiResponse(responseCode = "201", description = "Phiên luyện kèm 5 câu hỏi")
    @ApiResponse(responseCode = "400", description = "VALIDATION_ERROR: thiếu jobId")
    @ApiResponse(responseCode = "404", description = "NOT_FOUND: không có JD hoặc JD không còn tuyển")
    @ApiResponse(responseCode = "429", description = "RATE_LIMITED: hết lượt AI trong ngày")
    @ApiResponse(responseCode = "503", description = "AI_BAD_FORMAT (2 lần trả sai JSON), AI_DISABLED, AI_UNAVAILABLE "
            + "hoặc EXTERNAL_UNAVAILABLE")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PracticeResponse start(
            @Valid @RequestBody StartPracticeRequest request,
            @Parameter(hidden = true) @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
            @AuthenticationPrincipal AuthPrincipal principal) {
        return service.start(principal.getUserId(), request.jobId(), authorization);
    }

    @Operation(
            summary = "Trả lời một câu và nhận điểm",
            description = "Vai trò: CANDIDATE. AI chấm 0–10 theo đúng, đủ, rõ ràng; kèm nhận xét và gợi ý câu trả lời tốt hơn. "
                    + "Câu trả lời trống trả 400 và không gọi AI. Mỗi câu chỉ chấm một lần.")
    @ApiResponse(responseCode = "200", description = "Câu hỏi đã có answer, score, feedback, suggestion")
    @ApiResponse(responseCode = "400", description = "VALIDATION_ERROR: câu trả lời trống hoặc quá 4000 ký tự")
    @ApiResponse(responseCode = "404", description = "NOT_FOUND: không có phiên hoặc câu hỏi")
    @ApiResponse(responseCode = "409", description = "CONFLICT: câu đã chấm hoặc phiên đã kết thúc")
    @ApiResponse(responseCode = "429", description = "RATE_LIMITED: hết lượt AI trong ngày")
    @ApiResponse(responseCode = "503", description = "AI_BAD_FORMAT, AI_DISABLED hoặc AI_UNAVAILABLE")
    @PostMapping("/{id}/questions/{questionId}/answer")
    public PracticeQuestionResponse answer(
            @PathVariable UUID id,
            @PathVariable UUID questionId,
            @Valid @RequestBody PracticeAnswerRequest request,
            @AuthenticationPrincipal AuthPrincipal principal) {
        return service.answer(principal.getUserId(), id, questionId, request.answer());
    }

    @Operation(
            summary = "Kết thúc phiên",
            description = "Vai trò: CANDIDATE. overallScore là trung bình 5 câu (1 chữ số thập phân); AI tóm tắt điểm mạnh/yếu.")
    @ApiResponse(responseCode = "200", description = "Phiên, status = DONE")
    @ApiResponse(responseCode = "400", description = "BAD_REQUEST: còn câu chưa trả lời")
    @ApiResponse(responseCode = "404", description = "NOT_FOUND: không có phiên")
    @ApiResponse(responseCode = "409", description = "CONFLICT: phiên đã kết thúc")
    @ApiResponse(responseCode = "503", description = "AI_DISABLED hoặc AI_UNAVAILABLE")
    @PostMapping("/{id}/finish")
    public PracticeResponse finish(@PathVariable UUID id, @AuthenticationPrincipal AuthPrincipal principal) {
        return service.finish(principal.getUserId(), id);
    }

    @Operation(summary = "Lịch sử luyện phỏng vấn", description = "Vai trò: CANDIDATE. Mới nhất trước; questions rỗng.")
    @GetMapping
    public List<PracticeResponse> history(@AuthenticationPrincipal AuthPrincipal principal) {
        return service.history(principal.getUserId());
    }

    @Operation(summary = "Chi tiết một phiên", description = "Vai trò: CANDIDATE. Đủ câu hỏi, câu trả lời, điểm, nhận xét.")
    @ApiResponse(responseCode = "404", description = "NOT_FOUND: không có phiên hoặc phiên của người khác")
    @GetMapping("/{id}")
    public PracticeResponse get(@PathVariable UUID id, @AuthenticationPrincipal AuthPrincipal principal) {
        return service.get(principal.getUserId(), id);
    }
}
