package com.rikkei.jobs.profile.controller;
import com.rikkei.jobs.common.config.security.principle.*;
import com.rikkei.jobs.profile.dto.InternshipResponse;
import com.rikkei.jobs.profile.service.InternshipService;
import com.rikkei.jobs.profile.service.sync.SyncService;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/profiles") @RequiredArgsConstructor
public class InternshipController {
    private final InternshipService service;
    private final SyncService sync;
    @GetMapping("/me/internships") @PreAuthorize(Roles.CANDIDATE)
    public List<InternshipResponse> mine(@AuthenticationPrincipal AuthPrincipal principal) {
        sync.syncInBackgroundIfStale(principal.getUserId());
        return service.mine(principal.getUserId());
    }
    @GetMapping("/{userId}/internships") @PreAuthorize(Roles.AUTHENTICATED)
    public List<InternshipResponse> ofUser(@AuthenticationPrincipal AuthPrincipal principal, @PathVariable UUID userId) {
        return service.ofUser(userId,principal.getUserId());
    }
}
