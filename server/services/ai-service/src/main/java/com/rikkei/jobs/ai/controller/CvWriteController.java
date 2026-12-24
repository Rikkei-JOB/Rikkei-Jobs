package com.rikkei.jobs.ai.controller;

import com.rikkei.jobs.ai.dto.request.AiWriteRequest;
import com.rikkei.jobs.ai.dto.response.AiDraftResponse;
import com.rikkei.jobs.ai.service.CvWriteService;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Qua gateway: /api/v1/cvs/{id}/ai-write, /api/v1/cvs/{id}/ai-drafts, /api/v1/ai-drafts/** (AI-02). */
@Tag(name = "AI viết CV")
@RestController
@RequiredArgsConstructor
@PreAuthorize(Roles.CANDIDATE)
public class CvWriteController {

    private final CvWriteService service;

    @Operation(
            summary = "AI viết phần Giới thiệu hoặc mô tả dự án",
            description = "Vai trò: CANDIDATE, chủ CV. Chỉ dùng dữ kiện trong hồ sơ; có jobId thì nhấn vào kỹ năng JD cần mà "
                    + "ứng viên đã có. Kỹ năng và con số không có trong dữ kiện nằm ở warnings. Chưa ghi gì vào CV.")
    @ApiResponse(responseCode = "201", description = "Bản nháp")
    @ApiResponse(responseCode = "400", description = "VALIDATION_ERROR / BAD_REQUEST: sai section, projectId, hoặc hồ sơ chưa đủ dữ liệu")
    @ApiResponse(responseCode = "404", description = "NOT_FOUND: không có CV, dự án hoặc JD")
    @ApiResponse(responseCode = "429", description = "RATE_LIMITED: hết lượt AI trong ngày")
    @ApiResponse(responseCode = "503", description = "AI_DISABLED, AI_UNAVAILABLE hoặc EXTERNAL_UNAVAILABLE")
    @PostMapping("/cvs/{cvId}/ai-write")
    @ResponseStatus(HttpStatus.CREATED)
    public AiDraftResponse write(
            @PathVariable UUID cvId,
            @Valid @RequestBody AiWriteRequest request,
            @Parameter(hidden = true) @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
            @AuthenticationPrincipal AuthPrincipal principal) {
        return service.write(principal.getUserId(), cvId, request, authorization);
    }

    @Operation(summary = "Lịch sử bản nháp của một CV", description = "Vai trò: CANDIDATE. Mới nhất trước; chỉ bản nháp của mình.")
    @GetMapping("/cvs/{cvId}/ai-drafts")
    public List<AiDraftResponse> history(@PathVariable UUID cvId, @AuthenticationPrincipal AuthPrincipal principal) {
        return service.history(principal.getUserId(), cvId);
    }

    @Operation(summary = "Dùng bản nháp", description = "Vai trò: CANDIDATE. Ghi nội dung vào đúng CV đó, hồ sơ và CV khác giữ nguyên.")
    @ApiResponse(responseCode = "200", description = "Bản nháp, status = ACCEPTED")
    @ApiResponse(responseCode = "404", description = "NOT_FOUND: không có bản nháp, CV hoặc dự án")
    @ApiResponse(responseCode = "409", description = "CONFLICT: bản nháp đã dùng hoặc đã bỏ")
    @ApiResponse(responseCode = "503", description = "EXTERNAL_UNAVAILABLE: không ghi được CV, bản nháp vẫn là DRAFT")
    @PostMapping("/ai-drafts/{id}/accept")
    public AiDraftResponse accept(
            @PathVariable UUID id,
            @Parameter(hidden = true) @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
            @AuthenticationPrincipal AuthPrincipal principal) {
        return service.accept(principal.getUserId(), id, authorization);
    }

    @Operation(summary = "Bỏ bản nháp", description = "Vai trò: CANDIDATE. CV giữ nguyên.")
    @ApiResponse(responseCode = "200", description = "Bản nháp, status = DISCARDED")
    @ApiResponse(responseCode = "404", description = "NOT_FOUND: không có bản nháp")
    @ApiResponse(responseCode = "409", description = "CONFLICT: bản nháp đã dùng hoặc đã bỏ")
    @PostMapping("/ai-drafts/{id}/discard")
    public AiDraftResponse discard(@PathVariable UUID id, @AuthenticationPrincipal AuthPrincipal principal) {
        return service.discard(principal.getUserId(), id);
    }
}
