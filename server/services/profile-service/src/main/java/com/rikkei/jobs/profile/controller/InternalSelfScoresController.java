package com.rikkei.jobs.profile.controller;

import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.common.config.exception.ForbiddenException;
import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.config.security.principle.Roles;
import com.rikkei.jobs.common.dto.response.ErrorResponse;
import com.rikkei.jobs.profile.dto.InternalSelfScoreItem;
import com.rikkei.jobs.profile.service.SkillProfileService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Nội bộ: assessment-service ghi điểm tự khai của ứng viên theo kiểu gộp. */
@RestController
@RequestMapping("/internal/profiles")
public class InternalSelfScoresController {
    private final SkillProfileService service;
    private final String key;

    public InternalSelfScoresController(SkillProfileService service,
        @Value("${app.profile.internal-service-key:}") String key) {
        this.service = service;
        this.key = key;
    }

    @PostMapping("/{userId}/self-scores")
    @PreAuthorize(Roles.CANDIDATE)
    public ResponseEntity<Object> mergeSelfScores(
        @AuthenticationPrincipal AuthPrincipal principal,
        @PathVariable UUID userId,
        @RequestHeader(value = "X-Internal-Key", required = false) String provided,
        @RequestBody List<InternalSelfScoreItem> body
    ) {
        if (key == null || key.isBlank() || provided == null || !MessageDigest.isEqual(
            key.getBytes(StandardCharsets.UTF_8), provided.getBytes(StandardCharsets.UTF_8))) {
            // Trả {code, message} theo chuẩn lỗi của dịch vụ thay vì body mặc định của ResponseStatusException.
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(ErrorResponse.of("UNAUTHORIZED", "Khoá dịch vụ nội bộ không hợp lệ."));
        }
        if (principal == null || principal.getUserId() == null || !principal.getUserId().equals(userId)) {
            throw new ForbiddenException("Không được ghi điểm tự khai cho người dùng khác.");
        }
        if (body == null || body.isEmpty() || body.stream().anyMatch(Objects::isNull)) {
            throw new BadRequestException("Danh sách điểm tự khai không được rỗng hoặc chứa giá trị null.");
        }
        return ResponseEntity.ok(
            service.mergeSelfSkills(userId, body.stream().map(InternalSelfScoreItem::toSelfSkillRequest).toList()));
    }
}
