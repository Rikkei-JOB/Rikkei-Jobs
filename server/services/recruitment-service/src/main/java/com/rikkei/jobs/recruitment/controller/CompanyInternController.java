package com.rikkei.jobs.recruitment.controller;
import com.rikkei.jobs.recruitment.service.InternshipPlacementQueryService;
import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.dto.response.PageResponse;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
@RestController @RequiredArgsConstructor @PreAuthorize("hasRole('HR')")
public class CompanyInternController {
    private final InternshipPlacementQueryService queries;
    private final com.rikkei.jobs.recruitment.service.CompanyInternDetailService details;
    @GetMapping("/companies/me/interns/{userId}")
    public com.rikkei.jobs.recruitment.dto.CompanyInternDetailResponse detail(
        @AuthenticationPrincipal AuthPrincipal actor, @PathVariable("userId") UUID userId,
        @RequestParam(name="page",defaultValue="1") int page, @RequestParam(name="size",defaultValue="20") int size) {
        return details.get(actor.getCompanyId(),userId,page,size);
    }

    @GetMapping("/companies/me/interns")
    public PageResponse<Map<String,Object>> mine(@AuthenticationPrincipal AuthPrincipal actor,
        @RequestParam(name="page",defaultValue="1") int page,@RequestParam(name="size",defaultValue="20") int size) {
        return queries.companyInterns(actor.getCompanyId(),page,size);
    }
}
