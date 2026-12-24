package com.rikkei.jobs.ai.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.ai.dto.request.ChatMessageRequest;
import com.rikkei.jobs.ai.dto.request.CreateConversationRequest;
import com.rikkei.jobs.ai.dto.response.ChatMessageResponse;
import com.rikkei.jobs.ai.dto.response.ConversationResponse;
import com.rikkei.jobs.ai.exception.AiBlockedException;
import com.rikkei.jobs.ai.service.ChatService;
import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.config.security.principle.Roles;
import com.rikkei.jobs.common.dto.response.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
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

/** Qua gateway: /api/v1/me/conversations/** (AI-04). */
@Tag(name = "Trợ lý AI")
@RestController
@RequestMapping("/me/conversations")
@RequiredArgsConstructor
@PreAuthorize(Roles.CANDIDATE)
public class ChatController {

    private final ChatService service;
    private final ObjectMapper json;

    @Operation(summary = "Tạo hội thoại",
            description = "Vai trò: CANDIDATE. CAREER: hỏi đáp nghề nghiệp. INTERVIEW: luyện phỏng vấn theo jobId (AI-03 sinh 5 "
                    + "câu, tốn 1 lượt AI); đang luyện dở JD này thì trả lại hội thoại cũ.")
    @ApiResponse(responseCode = "201", description = "Hội thoại")
    @ApiResponse(responseCode = "400", description = "Thiếu mode, hoặc INTERVIEW không có jobId")
    @ApiResponse(responseCode = "404", description = "NOT_FOUND: không có JD hoặc JD không còn tuyển")
    @ApiResponse(responseCode = "429", description = "RATE_LIMITED: hết lượt AI trong ngày; errors.resetAt là lúc có lượt mới")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ConversationResponse create(
            @Valid @RequestBody CreateConversationRequest request,
            @Parameter(hidden = true) @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
            @AuthenticationPrincipal AuthPrincipal principal) {
        return service.create(principal.getUserId(), request.mode(), request.jobId(), authorization);
    }

    @Operation(summary = "Luyện lại từ đầu",
            description = "Vai trò: CANDIDATE. Chỉ buổi INTERVIEW chưa kết thúc: xoá câu hỏi, câu trả lời, điểm cũ và hỏi 5 câu mới "
                    + "(tốn 1 lượt AI). Lỗi thì buổi cũ giữ nguyên.")
    @ApiResponse(responseCode = "200", description = "Hội thoại, id không đổi")
    @ApiResponse(responseCode = "400", description = "Hội thoại CAREER")
    @ApiResponse(responseCode = "404", description = "NOT_FOUND: không có hội thoại, hoặc JD không còn tuyển")
    @ApiResponse(responseCode = "409", description = "CONFLICT: buổi luyện đã kết thúc")
    @ApiResponse(responseCode = "429", description = "RATE_LIMITED: hết lượt AI trong ngày; errors.resetAt là lúc có lượt mới")
    @ApiResponse(responseCode = "503", description = "AI_DISABLED, AI_UNAVAILABLE hoặc AI_BAD_FORMAT")
    @PostMapping("/{id}/restart")
    public ConversationResponse restart(
            @PathVariable UUID id,
            @Parameter(hidden = true) @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
            @AuthenticationPrincipal AuthPrincipal principal) {
        return service.restart(principal.getUserId(), id, authorization);
    }

    @Operation(summary = "Danh sách hội thoại của tôi", description = "Vai trò: CANDIDATE. Mới nhất trước.")
    @GetMapping
    public List<ConversationResponse> list(@AuthenticationPrincipal AuthPrincipal principal) {
        return service.list(principal.getUserId());
    }

    @Operation(summary = "Tin nhắn của một hội thoại", description = "Vai trò: CANDIDATE. Cũ trước.")
    @ApiResponse(responseCode = "404", description = "NOT_FOUND: không có hội thoại hoặc hội thoại của người khác")
    @GetMapping("/{id}/messages")
    public List<ChatMessageResponse> messages(@PathVariable UUID id, @AuthenticationPrincipal AuthPrincipal principal) {
        return service.messages(principal.getUserId(), id);
    }

    @Operation(summary = "Gửi tin và nhận câu trả lời dần (SSE)",
            description = "Vai trò: CANDIDATE. Trả text/event-stream: nhiều event delta {text}, rồi done (tin cuối của trợ lý) "
                    + "hoặc error {code, message}. Lỗi xảy ra trước chữ đầu tiên trả mã HTTP như API thường. "
                    + "Ngắt kết nối giữa chừng: phần đã gửi được lưu lại.")
    @ApiResponse(responseCode = "200", description = "text/event-stream")
    @ApiResponse(responseCode = "400", description = "VALIDATION_ERROR: tin trống hoặc quá 4000 ký tự")
    @ApiResponse(responseCode = "404", description = "NOT_FOUND: không có hội thoại hoặc hội thoại của người khác")
    @ApiResponse(responseCode = "409", description = "CONFLICT: questionId không phải câu hiện tại, hoặc đã trả lời hết câu")
    @ApiResponse(responseCode = "429", description = "RATE_LIMITED: hết lượt AI trong ngày; errors.resetAt là lúc có lượt mới")
    @ApiResponse(responseCode = "503", description = "AI_DISABLED, AI_UNAVAILABLE hoặc AI_BAD_FORMAT")
    @PostMapping("/{id}/messages")
    public void send(
            @PathVariable UUID id,
            @Valid @RequestBody ChatMessageRequest request,
            @Parameter(hidden = true) @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
            @AuthenticationPrincipal AuthPrincipal principal,
            HttpServletResponse response) {
        SseWriter sse = new SseWriter(response, json);
        try {
            ChatMessageResponse last = service.send(principal.getUserId(), id, request.content(), request.questionId(),
                    authorization, text -> sse.send("delta", Map.of("text", text)));
            if (last != null) {
                sse.send("done", last);
            }
        } catch (AiBlockedException e) {
            if (!sse.opened()) {
                throw e;
            }
            sse.send("error", ErrorResponse.of(e.code(), e.getMessage()));
        }
    }
}
