package com.rikkei.jobs.ai.controller;

import com.rikkei.jobs.ai.dto.response.AiStatusResponse;
import com.rikkei.jobs.ai.service.AiAdminService;
import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.config.security.principle.Roles;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Qua gateway: GET /api/v1/ai/status (AI-05). */
@Tag(name = "Quản trị AI")
@RestController
@RequiredArgsConstructor
public class AiStatusController {

    private final AiAdminService admin;

    @Operation(summary = "AI có đang bật không, tôi còn bao nhiêu lượt hôm nay",
            description = "Mọi vai trò đã đăng nhập. FE dùng để hiện \"AI đang tạm tắt\" ở các tính năng AI.")
    @GetMapping("/ai/status")
    @PreAuthorize(Roles.AUTHENTICATED)
    public AiStatusResponse status(@AuthenticationPrincipal AuthPrincipal principal) {
        return admin.status(principal.getUserId());
    }
}
