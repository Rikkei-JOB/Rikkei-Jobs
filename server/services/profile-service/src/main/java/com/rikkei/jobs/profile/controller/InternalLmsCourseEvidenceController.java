package com.rikkei.jobs.profile.controller;

import com.rikkei.jobs.common.dto.response.ErrorResponse;
import com.rikkei.jobs.profile.dto.LmsCourseEvidenceRequest;
import com.rikkei.jobs.profile.dto.LmsCourseEvidenceResult;
import com.rikkei.jobs.profile.service.SkillProfileService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Nội bộ: job hằng đêm của learning-service ghi bằng chứng khoá học LMS hoàn thành rồi tính lại điểm kỹ năng (DT-02).
 * Job không có JWT, nên đường này được mở ở tầng URL; khoá dịch vụ nội bộ (X-Internal-Key) là lớp bảo vệ duy nhất.
 */
@RestController
@RequestMapping("/internal/profiles")
public class InternalLmsCourseEvidenceController {
    private final SkillProfileService service;
    private final String key;

    public InternalLmsCourseEvidenceController(SkillProfileService service,
        @Value("${app.profile.internal-service-key:}") String key) {
        this.service = service;
        this.key = key;
    }

    @PostMapping("/{userId}/lms-course-evidence")
    public ResponseEntity<?> writeLmsCourseEvidence(@PathVariable UUID userId,
        @RequestHeader(value = "X-Internal-Key", required = false) String provided,
        @RequestBody LmsCourseEvidenceRequest request) {
        // Khoá chưa cấu hình (rỗng) thì từ chối mọi lời gọi; so khoá theo thời gian hằng định bằng MessageDigest.isEqual.
        if (key == null || key.isBlank() || provided == null || !MessageDigest.isEqual(
            key.getBytes(StandardCharsets.UTF_8), provided.getBytes(StandardCharsets.UTF_8))) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(ErrorResponse.of("UNAUTHORIZED", "Khoá dịch vụ nội bộ không hợp lệ."));
        }
        // Dữ liệu sai vẫn để service ném BadRequestException, GlobalExceptionHandler trả 400 (không bắt ở đây).
        LmsCourseEvidenceResult result = service.importLmsCourseEvidence(userId, request);
        return ResponseEntity.ok(result);
    }
}
