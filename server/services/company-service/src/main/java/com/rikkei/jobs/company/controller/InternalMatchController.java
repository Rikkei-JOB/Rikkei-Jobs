package com.rikkei.jobs.company.controller;
import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.company.dto.request.MatchBatchRequest;
import com.rikkei.jobs.company.dto.response.MatchBatchResponse;
import com.rikkei.jobs.company.service.impl.BatchMatchService;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/internal/jobs/{jobId}/match-scores")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('HR','STAFF')")
public class InternalMatchController {
    private final BatchMatchService matches;
    @PostMapping
    public MatchBatchResponse cached(@PathVariable UUID jobId, @Valid @RequestBody MatchBatchRequest request,
        @AuthenticationPrincipal AuthPrincipal viewer, @RequestHeader("Authorization") String authorization) {
        return matches.cached(jobId, request.userIds(), viewer, authorization);
    }
    @PostMapping("/refresh")
    public MatchBatchResponse refresh(@PathVariable UUID jobId, @Valid @RequestBody MatchBatchRequest request,
        @AuthenticationPrincipal AuthPrincipal viewer, @RequestHeader("Authorization") String authorization) {
        return matches.refresh(jobId, request.userIds(), viewer, authorization);
    }
}
