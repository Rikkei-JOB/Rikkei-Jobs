package com.rikkei.jobs.learning.controller;

import com.rikkei.jobs.common.dto.response.ErrorResponse;
import com.rikkei.jobs.learning.config.AppProperties;
import com.rikkei.jobs.learning.service.InternalTargetService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Nội bộ (DG-03): profile-service gọi để lấy mục tiêu nghề nghiệp và kỹ năng của vị trí mục tiêu khi tính chỉ số
 * năng lực chung. Không kèm JWT (người xem hồ sơ công khai không có token của chủ hồ sơ), nên đường này được mở
 * ở tầng URL trong {@link com.rikkei.jobs.learning.config.LearningSecurityConfig};
 * khoá dịch vụ nội bộ (X-Internal-Key) là lớp bảo vệ duy nhất.
 */
@RestController
@RequestMapping("/internal/users")
@RequiredArgsConstructor
public class InternalTargetController {

    private final InternalTargetService service;
    private final AppProperties properties;

    @GetMapping("/{userId}/target-skills")
    public ResponseEntity<?> targetSkills(@PathVariable UUID userId,
            @RequestHeader(value = "X-Internal-Key", required = false) String provided) {
        String key = properties.getInternal().getServiceKey();
        // Khoá chưa cấu hình (rỗng) thì từ chối mọi lời gọi; so khoá theo thời gian hằng định bằng MessageDigest.isEqual.
        if (key == null || key.isBlank() || provided == null || !MessageDigest.isEqual(
                key.getBytes(StandardCharsets.UTF_8), provided.getBytes(StandardCharsets.UTF_8))) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ErrorResponse.of("UNAUTHORIZED", "Khoá dịch vụ nội bộ không hợp lệ."));
        }
        return ResponseEntity.ok(service.targetSkills(userId));
    }
}
