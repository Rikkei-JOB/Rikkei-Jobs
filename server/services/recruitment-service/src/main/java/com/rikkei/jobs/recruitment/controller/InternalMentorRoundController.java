package com.rikkei.jobs.recruitment.controller;

import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.config.security.principle.Roles;
import com.rikkei.jobs.recruitment.dto.response.MentorEvaluationRoundResponse;
import com.rikkei.jobs.recruitment.service.InterviewRoundService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Nội bộ (DG-04): assessment-service lấy các vòng mentor đang đăng nhập được mời. */
@RestController
public class InternalMentorRoundController {
    private final InterviewRoundService rounds;
    private final String key;

    public InternalMentorRoundController(InterviewRoundService rounds,
        @Value("${app.recruitment.internal-service-key:}") String key) {
        this.rounds = rounds;
        this.key = key;
    }

    @GetMapping("/internal/mentor-rounds")
    @PreAuthorize(Roles.MENTOR)
    public List<MentorEvaluationRoundResponse> list(@AuthenticationPrincipal AuthPrincipal actor,
        @RequestHeader(value = "X-Internal-Key", required = false) String provided) {
        if (key == null || key.isBlank() || provided == null || !MessageDigest.isEqual(
            key.getBytes(StandardCharsets.UTF_8), provided.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid internal service key");
        }
        return rounds.listForEvaluation(actor);
    }
}
