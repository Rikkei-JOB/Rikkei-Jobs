package com.rikkei.jobs.identity.controller;

import com.rikkei.jobs.identity.service.EvaluationIdentityService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/internal/evaluation-identities")
public class InternalEvaluationIdentityController {
    private final EvaluationIdentityService identity;

    public record CandidateRequest(@NotBlank @Size(max = 100) String lmsUserId) {}
    public record CandidateResponse(UUID userId) {}
    public record MentorRequest(@NotBlank @Email @Size(max = 255) String mentorEmail) {}
    public record MentorResponse(UUID mentorId) {}
    public record MentorEmailResponse(String email) {}
    public record SessionRequest(@NotNull UUID mentorId, @NotNull UUID evaluationId, @NotNull UUID linkId,
                                 @NotNull Instant linkExpiresAt) {}

    @PostMapping("/candidate")
    public CandidateResponse candidate(@Valid @RequestBody CandidateRequest request) {
        return new CandidateResponse(identity.candidateId(request.lmsUserId()));
    }

    @PostMapping("/mentor")
    public MentorResponse mentor(@Valid @RequestBody MentorRequest request) {
        return new MentorResponse(identity.mentorId(request.mentorEmail()));
    }

    @GetMapping("/mentor/{id}")
    public MentorEmailResponse mentorEmail(@PathVariable("id") UUID id) {
        return new MentorEmailResponse(identity.mentorEmail(id));
    }

    @PostMapping("/session")
    public ResponseEntity<EvaluationIdentityService.IssuedSession> session(@Valid @RequestBody SessionRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(
                identity.issue(request.mentorId(), request.evaluationId(), request.linkId(), request.linkExpiresAt()));
    }
}
