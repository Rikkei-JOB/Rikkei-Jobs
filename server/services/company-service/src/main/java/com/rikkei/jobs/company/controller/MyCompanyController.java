package com.rikkei.jobs.company.controller;

import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.config.security.principle.Roles;
import com.rikkei.jobs.company.dto.request.UpdateCompanyRequest;
import com.rikkei.jobs.company.dto.response.CompanyInterviewerResponse;
import com.rikkei.jobs.company.dto.response.CompanyResponse;
import com.rikkei.jobs.company.service.CompanyInterviewerService;
import com.rikkei.jobs.company.service.CompanyService;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Công ty chỉ được xác định từ userId của JWT (qua company_hr), không đọc claim companyId hay id nào trong body. */
@RestController
@RequestMapping("/companies/me")
@RequiredArgsConstructor
public class MyCompanyController {

    private final CompanyService companyService;
    private final CompanyInterviewerService interviewers;

    @GetMapping("/interviewers")
    @PreAuthorize(Roles.HR)
    public List<CompanyInterviewerResponse> interviewers(@AuthenticationPrincipal AuthPrincipal principal) {
        return interviewers.listForHr(principal.getUserId());
    }

    @GetMapping
    @PreAuthorize(Roles.HR)
    public CompanyResponse get(@AuthenticationPrincipal AuthPrincipal principal) {
        return companyService.getMine(principal.getUserId());
    }

    /** {@code images}: không gửi thì giữ nguyên ảnh đang lưu, {@code []} thì xoá hết; chỉ nhận URL Cloudinary của hệ thống, tối đa 8 ảnh. */
    @PutMapping
    @PreAuthorize(Roles.HR)
    public CompanyResponse update(@Valid @RequestBody UpdateCompanyRequest request,
                                  @AuthenticationPrincipal AuthPrincipal principal) {
        return companyService.updateMine(principal.getUserId(), request);
    }

    @PostMapping(value = "/logo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(Roles.HR)
    public CompanyResponse uploadLogo(@RequestParam("file") MultipartFile file,
                                      @AuthenticationPrincipal AuthPrincipal principal) {
        return companyService.updateMyLogo(principal.getUserId(), file);
    }
}
