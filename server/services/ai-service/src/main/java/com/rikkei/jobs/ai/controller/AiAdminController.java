package com.rikkei.jobs.ai.controller;

import com.rikkei.jobs.ai.dto.request.AiConfigRequest;
import com.rikkei.jobs.ai.dto.request.AiTestPromptRequest;
import com.rikkei.jobs.ai.dto.response.AiConfigResponse;
import com.rikkei.jobs.ai.dto.response.AiLogResponse;
import com.rikkei.jobs.ai.dto.response.AiTestPromptResponse;
import com.rikkei.jobs.ai.dto.response.AiUsageSummaryResponse;
import com.rikkei.jobs.ai.entity.AiCallStatus;
import com.rikkei.jobs.ai.entity.AiFeature;
import com.rikkei.jobs.ai.service.AiAdminService;
import com.rikkei.jobs.ai.service.AiConfigService;
import com.rikkei.jobs.ai.service.AiResult;
import com.rikkei.jobs.ai.service.AiService;
import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.config.security.principle.Roles;
import com.rikkei.jobs.common.dto.response.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Qua gateway: /api/v1/admin/ai-config, /api/v1/admin/ai-logs, /api/v1/admin/ai-usage/summary (AI-05). Chỉ ADMIN. */
@Tag(name = "Quản trị AI")
@RestController
@RequiredArgsConstructor
@PreAuthorize(Roles.ADMIN)
public class AiAdminController {

    private final AiAdminService admin;
    private final AiConfigService configService;
    private final AiService aiService;

    @Operation(summary = "Cấu hình AI đang dùng", description = "Vai trò: ADMIN. "
            + "keyLast4 là 4 ký tự cuối của API key đang dùng; không bao giờ trả cả key.")
    @ApiResponse(responseCode = "200", description = "Cấu hình hiện tại")
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: không phải ADMIN")
    @GetMapping("/admin/ai-config")
    public AiConfigResponse config() {
        return admin.config();
    }

    @Operation(summary = "Đổi cấu hình AI", description = "Vai trò: ADMIN. Có hiệu lực ngay cho lần gọi AI tiếp theo, "
            + "không cần khởi động lại. apiKey trống thì giữ key cũ nếu baseUrl không đổi. Khi bật AI, đổi địa chỉ, model hoặc key thì hỏi thử nhà cung cấp trước, lỗi thì không lưu. enabled=false: mọi tính năng AI báo \"AI đang tạm tắt\".")
    @ApiResponse(responseCode = "200", description = "Cấu hình sau khi lưu")
    @ApiResponse(responseCode = "400", description = "VALIDATION_ERROR: nhiệt độ 0–2, max token 1–8192, hạn mức 1–10000. "
            + "BAD_REQUEST: địa chỉ API không hợp lệ, thiếu hoặc sai model, key")
    @ApiResponse(responseCode = "503", description = "AI_UNAVAILABLE: chưa kiểm tra được với nhà cung cấp; "
            + "AI_KEY_STORAGE_UNAVAILABLE: máy chủ chưa đặt AI_KEY_ENCRYPTION_KEY")
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: không phải ADMIN")
    @PutMapping("/admin/ai-config")
    public AiConfigResponse update(@Valid @RequestBody AiConfigRequest request,
            @AuthenticationPrincipal AuthPrincipal principal) {
        return admin.toResponse(configService.update(request, principal.getUserId()));
    }

    @Operation(summary = "Thử một prompt", description = "Vai trò: ADMIN. Gọi AI với cấu hình đang lưu như mọi tính năng "
            + "(che dữ liệu, tính lượt của quản trị, ghi nhật ký feature=TEST).")
    @ApiResponse(responseCode = "200", description = "Prompt đã che và câu trả lời")
    @ApiResponse(responseCode = "429", description = "RATE_LIMITED: hết lượt hôm nay")
    @ApiResponse(responseCode = "503", description = "AI_DISABLED: AI đang tắt; AI_UNAVAILABLE: mô hình lỗi hoặc quá hạn")
    @PostMapping("/admin/ai-config/test-prompt")
    public AiTestPromptResponse testPrompt(@Valid @RequestBody AiTestPromptRequest request,
            @AuthenticationPrincipal AuthPrincipal principal) {
        AiResult result = aiService.call(principal.getUserId(), AiFeature.TEST, request.prompt());
        return new AiTestPromptResponse(result.maskedPrompt(), result.text());
    }

    @Operation(summary = "Nhật ký gọi AI", description = "Vai trò: ADMIN. Mới nhất trước. from/to là ngày (giờ Việt Nam), "
            + "gồm cả hai đầu. Prompt và phản hồi đã che email, số điện thoại, CCCD.")
    @ApiResponse(responseCode = "200", description = "{items, total, page, size}")
    @ApiResponse(responseCode = "400", description = "BAD_REQUEST: page/size sai, to trước from")
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: không phải ADMIN")
    @GetMapping("/admin/ai-logs")
    public PageResponse<AiLogResponse> logs(
            @RequestParam(required = false) AiFeature feature,
            @RequestParam(required = false) UUID userId,
            @RequestParam(required = false) AiCallStatus status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return admin.logs(feature, userId, status, from, to, page, size);
    }

    @Operation(summary = "Thống kê lượt dùng AI", description = "Vai trò: ADMIN. Lượt theo ngày (đủ mọi ngày, kể cả 0), "
            + "theo tính năng, và tổng token. Mặc định 14 ngày gần nhất, tối đa 92 ngày.")
    @ApiResponse(responseCode = "200", description = "Thống kê")
    @ApiResponse(responseCode = "400", description = "BAD_REQUEST: to trước from hoặc quá 92 ngày")
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: không phải ADMIN")
    @GetMapping("/admin/ai-usage/summary")
    public AiUsageSummaryResponse summary(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return admin.summary(from, to);
    }
}
