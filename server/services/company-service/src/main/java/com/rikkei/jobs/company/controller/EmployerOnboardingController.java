package com.rikkei.jobs.company.controller;

import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.dto.response.PageResponse;
import com.rikkei.jobs.company.dto.request.CreateCompanyRequest;
import com.rikkei.jobs.company.dto.request.CreateHrAccountRequest;
import com.rikkei.jobs.company.dto.response.*;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.service.CompanyService;
import com.rikkei.jobs.company.service.HrAccountService;
import com.rikkei.jobs.company.service.StaffCompanyService;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/companies/hr-onboarding")
@PreAuthorize("hasAnyRole('STAFF','ADMIN')")
@RequiredArgsConstructor
public class EmployerOnboardingController {
    private final CompanyService companies;
    private final HrAccountService accounts;
    private final StaffCompanyService directory;

    @GetMapping
    public PageResponse<StaffCompanyItem> search(@RequestParam(defaultValue = "") String q) {
        return directory.search(q, CompanyStatus.ACTIVE, 1, 20);
    }

    @GetMapping("/{id}")
    public StaffCompanyDetail company(@PathVariable UUID id) {
        return directory.detail(id);
    }

    @PostMapping
    public CompanyResponse create(@Valid @RequestBody CreateCompanyRequest body,
                                  @AuthenticationPrincipal AuthPrincipal admin) {
        return companies.create(body, admin.getUserId());
    }

    @PostMapping("/{id}/hr-accounts")
    public HrAccountResponse provision(@PathVariable UUID id, @Valid @RequestBody CreateHrAccountRequest body) {
        return accounts.create(id, body);
    }
}
