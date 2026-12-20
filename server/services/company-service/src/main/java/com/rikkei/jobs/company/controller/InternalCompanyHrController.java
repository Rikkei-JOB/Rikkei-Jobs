package com.rikkei.jobs.company.controller;

import com.rikkei.jobs.company.dto.response.CompanyInterviewerResponse;
import com.rikkei.jobs.company.service.CompanyInterviewerService;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/companies/{companyId}/interviewers")
@RequiredArgsConstructor
public class InternalCompanyHrController {
    private final CompanyInterviewerService interviewers;

    @GetMapping("/{interviewerId}")
    public CompanyInterviewerResponse resolve(@PathVariable UUID companyId, @PathVariable UUID interviewerId) {
        return interviewers.resolve(companyId, interviewerId);
    }
}
