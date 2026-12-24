package com.rikkei.jobs.identity.controller;

import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.identity.service.GoogleHrReviews;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/auth/hr-requests")
@PreAuthorize("hasAnyRole('STAFF','ADMIN')")
@RequiredArgsConstructor
public class GoogleHrReviewController {
    private final GoogleHrReviews reviews;

    public record Decision(@NotNull Boolean approve, UUID companyId) {}

    @GetMapping
    public List<GoogleHrReviews.Item> pending() { return reviews.pending(); }

    @PostMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void decide(@PathVariable UUID id, @Valid @RequestBody Decision decision,
                       @AuthenticationPrincipal AuthPrincipal staff) {
        reviews.decide(id, decision.approve(), decision.companyId(), staff.getUserId());
    }
}
