package com.rikkei.jobs.profile.controller;

import com.rikkei.jobs.common.config.security.principle.Roles;
import com.rikkei.jobs.profile.dto.MentorEvaluationDtos.CandidateSummary;
import com.rikkei.jobs.profile.dto.MentorEvaluationDtos.MentorInternship;
import com.rikkei.jobs.profile.dto.MentorEvaluationDtos.MentorLookup;
import com.rikkei.jobs.profile.service.MentorEvaluationQueryService;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Nội bộ (DG-04): assessment-service lấy thực tập sinh của mentor và tóm tắt người được đánh giá. */
@RestController
@PreAuthorize(Roles.MENTOR)
public class InternalMentorEvaluationController {
    private final MentorEvaluationQueryService service;
    private final String key;

    public InternalMentorEvaluationController(MentorEvaluationQueryService service,
            @Value("${app.profile.internal-service-key:}") String key) {
        this.service = service;
        this.key = key;
    }

    @PostMapping("/internal/mentor-internships")
    public List<MentorInternship> internships(@Valid @RequestBody MentorLookup request,
            @RequestHeader(value = "X-Internal-Key", required = false) String provided) {
        verify(provided);
        return service.internships(request.mentorEmail());
    }

    /** Không truyền {@code batchId} (phiếu phỏng vấn) thì lấy đợt thực tập gần nhất của ứng viên. */
    @GetMapping("/internal/profiles/{userId}/evaluation-summary")
    public CandidateSummary summary(@PathVariable UUID userId, @RequestParam(required = false) String batchId,
            @RequestHeader(value = "X-Internal-Key", required = false) String provided) {
        verify(provided);
        return service.summary(userId, batchId);
    }

    private void verify(String provided) {
        if (key == null || key.isBlank() || provided == null || !MessageDigest.isEqual(
                key.getBytes(StandardCharsets.UTF_8), provided.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Khoá dịch vụ nội bộ không hợp lệ.");
        }
    }
}
