package com.rikkei.jobs.recruitment.controller;

import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.recruitment.service.JobBoardService;
import com.rikkei.jobs.recruitment.dto.request.OnboardingFilter;
import com.rikkei.jobs.recruitment.entity.ApplicationStatus;
import java.math.BigDecimal;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController @RequiredArgsConstructor
@RequestMapping("/recruitment/jobs/{jobId}/board")
@PreAuthorize("hasAnyRole('HR','STAFF')")
public class JobBoardController {
    private final JobBoardService service;
    @GetMapping
    public JobBoardService.Board board(@AuthenticationPrincipal AuthPrincipal actor,@PathVariable UUID jobId,
        @RequestHeader("Authorization") String bearer,@RequestParam(required=false) String q,
        @RequestParam(required=false) BigDecimal minScore,@RequestParam(required=false) BigDecimal maxScore,
        @RequestParam(defaultValue="ALL") String matchState,@RequestParam(defaultValue="30") int limit,
        @RequestParam(required=false) ApplicationStatus status,@RequestParam(required=false) String cursor,
        @RequestParam(required=false) OnboardingFilter onboarding) {
        return service.board(actor,jobId,bearer,q,minScore,maxScore,matchState,limit,status,cursor,onboarding);
    }
    @PostMapping("/matches/refresh")
    public JobBoardService.Refresh refresh(@AuthenticationPrincipal AuthPrincipal actor,@PathVariable UUID jobId,
        @RequestHeader("Authorization") String bearer,@RequestParam(required=false) String cursor,@RequestParam(defaultValue="100") int limit) {
        return service.refresh(actor,jobId,bearer,cursor,limit);
    }
}
