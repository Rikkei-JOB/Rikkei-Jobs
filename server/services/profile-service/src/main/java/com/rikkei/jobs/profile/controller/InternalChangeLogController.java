package com.rikkei.jobs.profile.controller;

import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.profile.dto.admin.AdminDtos.ExternalChangeLogRequest;
import com.rikkei.jobs.profile.dto.admin.AdminDtos.ExternalChangeLogResult;
import com.rikkei.jobs.profile.service.admin.ChangeLogService;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Nội bộ (NT-12): assessment-service ghi nhật ký khi ADMIN sửa mẫu phiếu đánh giá, để Lịch sử thay đổi gom một chỗ.
 * Cần cả khoá nội bộ lẫn token ADMIN được chuyển tiếp; người sửa lấy từ token, không tin theo body.
 * Gateway không mở /internal/**.
 */
@RestController
public class InternalChangeLogController {
    private final ChangeLogService changeLogs;
    private final String key;

    public InternalChangeLogController(ChangeLogService changeLogs,
                                       @Value("${app.profile.internal-service-key:}") String key) {
        this.changeLogs = changeLogs;
        this.key = key;
    }

    @PostMapping("/internal/change-logs")
    @PreAuthorize("hasRole('ADMIN')")
    public ExternalChangeLogResult record(@RequestHeader(value = "X-Internal-Key", required = false) String provided,
                                          @Valid @RequestBody ExternalChangeLogRequest request,
                                          @AuthenticationPrincipal AuthPrincipal principal) {
        if (key == null || key.isBlank() || provided == null || !MessageDigest.isEqual(
                key.getBytes(StandardCharsets.UTF_8), provided.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid internal service key");
        }
        return new ExternalChangeLogResult(changeLogs.recordExternal(request, principal.getUserId()));
    }
}
