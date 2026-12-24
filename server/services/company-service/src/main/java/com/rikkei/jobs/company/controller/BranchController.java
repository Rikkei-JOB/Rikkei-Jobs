package com.rikkei.jobs.company.controller;

import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.config.security.principle.Roles;
import com.rikkei.jobs.company.dto.request.BranchRequest;
import com.rikkei.jobs.company.dto.request.BranchStatusRequest;
import com.rikkei.jobs.company.dto.response.BranchResponse;
import com.rikkei.jobs.company.entity.BranchStatus;
import com.rikkei.jobs.company.service.BranchService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Chi nhánh thuộc công ty chỉ được xác định từ userId của JWT (qua company_hr), không đọc claim companyId hay companyId trong body/URL. */
@RestController
@RequestMapping("/companies/me/branches")
@RequiredArgsConstructor
public class BranchController {

    private final BranchService branchService;

    @GetMapping
    @PreAuthorize(Roles.HR)
    public List<BranchResponse> list(
            @RequestParam(required = false) BranchStatus status,
            @AuthenticationPrincipal AuthPrincipal principal) {
        return branchService.list(principal.getUserId(), status);
    }

    @PostMapping
    @PreAuthorize(Roles.HR)
    public ResponseEntity<BranchResponse> create(
            @Valid @RequestBody BranchRequest request,
            @AuthenticationPrincipal AuthPrincipal principal) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(branchService.create(principal.getUserId(), request));
    }

    @PutMapping("/{id}")
    @PreAuthorize(Roles.HR)
    public BranchResponse update(
            @PathVariable UUID id,
            @Valid @RequestBody BranchRequest request,
            @AuthenticationPrincipal AuthPrincipal principal) {
        return branchService.update(principal.getUserId(), id, request);
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize(Roles.HR)
    public BranchResponse changeStatus(
            @PathVariable UUID id,
            @Valid @RequestBody BranchStatusRequest request,
            @AuthenticationPrincipal AuthPrincipal principal) {
        return branchService.changeStatus(principal.getUserId(), id, request.getStatus());
    }
}
