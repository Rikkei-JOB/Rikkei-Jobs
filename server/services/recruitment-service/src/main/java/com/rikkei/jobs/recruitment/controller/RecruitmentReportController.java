package com.rikkei.jobs.recruitment.controller;

import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.recruitment.report.*;
import io.swagger.v3.oas.annotations.Operation;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/reports/recruitment")
@PreAuthorize("hasAnyRole('HR','STAFF')")
public class RecruitmentReportController {
    private final RecruitmentReportService reports;
    private final RecruitmentReportWorkbook workbook;

    public RecruitmentReportController(RecruitmentReportService reports, RecruitmentReportWorkbook workbook) {
        this.reports = reports;
        this.workbook = workbook;
    }

    @GetMapping
    @Operation(summary = "Báo cáo tuyển dụng theo khoảng ngày")
    public ResponseEntity<RecruitmentReportResponse> report(@ParameterObject @ModelAttribute RecruitmentReportQuery query,
        @AuthenticationPrincipal AuthPrincipal principal) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(reports.generate(query, principal).report());
    }

    @GetMapping("/export")
    @Operation(summary = "Xuất báo cáo tuyển dụng ra Excel")
    public ResponseEntity<byte[]> export(@ParameterObject @ModelAttribute RecruitmentReportQuery query,
        @AuthenticationPrincipal AuthPrincipal principal) {
        var result = reports.generate(query, principal);
        var filename = "bao-cao-tuyen-dung-" + result.filter().from() + "-" + result.filter().to() + ".xlsx";
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(filename).build().toString())
            .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
            .body(workbook.write(result, principal.getRole() == Role.STAFF));
    }
}
