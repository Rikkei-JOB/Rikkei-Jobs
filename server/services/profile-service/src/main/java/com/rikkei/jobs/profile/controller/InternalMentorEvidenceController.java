package com.rikkei.jobs.profile.controller;

import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.profile.dto.MentorEvidenceRequest;
import com.rikkei.jobs.profile.service.SkillProfileService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Nội bộ: assessment-service ghi bằng chứng kỹ năng của mentor rồi kích hoạt tính lại điểm HS-01. */
@RestController
@RequestMapping("/internal/profiles")
public class InternalMentorEvidenceController {
    public record MentorEvidenceResult(String evaluationRef, int recordCount) {}
    private final SkillProfileService service;
    private final String key;
    private final String evaluationKey;

    public InternalMentorEvidenceController(SkillProfileService service,
        @Value("${app.profile.internal-service-key:}") String key,
        @Value("${app.evaluation.internal-key:${INTERNAL_SERVICE_KEY:}}") String evaluationKey) {
        this.service = service;
        this.key = key;
        this.evaluationKey = evaluationKey;
    }

    @PostMapping("/{userId}/mentor-skills")
    @PreAuthorize("hasAnyRole('MENTOR','ADMIN')")
    public MentorEvidenceResult writeMentorSkills(@PathVariable UUID userId,
        @RequestHeader(value = "X-Internal-Key", required = false) String provided,
        @RequestBody MentorEvidenceRequest request) {
        return importEvidence(userId, key, provided, request);
    }

    @PostMapping("/{userId}/assessment-mentor-skills")
    public MentorEvidenceResult writeScopedAssessmentEvidence(@PathVariable UUID userId,
        @RequestHeader(value = "X-Internal-Key", required = false) String provided,
        @RequestBody MentorEvidenceRequest request) {
        return importEvidence(userId, evaluationKey, provided, request);
    }

    private MentorEvidenceResult importEvidence(UUID userId, String expectedKey, String provided,
            MentorEvidenceRequest request) {
        if (expectedKey == null || expectedKey.isBlank() || provided == null || !MessageDigest.isEqual(
            expectedKey.getBytes(StandardCharsets.UTF_8), provided.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Khoá dịch vụ nội bộ không hợp lệ.");
        }
        if (request == null) throw new BadRequestException("Thiếu nội dung yêu cầu.");
        service.importMentorEvidence(userId, request.evaluationRef(), request.records());
        return new MentorEvidenceResult(request.evaluationRef(), request.records().size());
    }
}
