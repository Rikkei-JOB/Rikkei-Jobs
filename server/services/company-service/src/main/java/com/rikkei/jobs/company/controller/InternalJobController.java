package com.rikkei.jobs.company.controller;

import com.rikkei.jobs.company.dto.response.InterviewBranchesResponse;
import com.rikkei.jobs.company.dto.response.JobOfferBranchesResponse;
import com.rikkei.jobs.company.dto.response.JobOfferLocationResponse;
import org.springframework.web.bind.annotation.RequestParam;
import com.rikkei.jobs.company.dto.response.JobApplicationContextResponse;
import com.rikkei.jobs.company.dto.response.JobSkillsResponse;
import com.rikkei.jobs.company.service.JobContextService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** API nội bộ cho các service khác (UT-01, DT-01); gateway không định tuyến, bảo vệ bằng X-Internal-Key. */
@Tag(name = "Nội bộ")
@RestController
@RequestMapping("/internal/jobs")
@RequiredArgsConstructor
public class InternalJobController {

    private final JobContextService jobContextService;

    @GetMapping("/{jobId}/offer-branches")
    public JobOfferBranchesResponse offerBranches(
            @PathVariable("jobId") UUID jobId, @RequestParam("companyId") UUID companyId) {
        return jobContextService.offerBranches(jobId, companyId);
    }

    @GetMapping("/{jobId}/offer-location")
    public JobOfferLocationResponse offerLocation(
        @PathVariable("jobId") UUID jobId, @RequestParam("companyId") UUID companyId) {
        return jobContextService.offerLocation(jobId, companyId);
    }

    @Operation(
            summary = "Chi nhánh theo tỉnh của JD cho lịch phỏng vấn",
            description = "Vai trò: dịch vụ nội bộ (header X-Internal-Key), không dùng JWT. "
                    + "Chỉ trả chi nhánh ACTIVE của công ty trong request thuộc các tỉnh của JD; "
                    + "JD chưa có tỉnh trả về mảng rỗng.")
    @ApiResponse(responseCode = "200", description = "Các tỉnh của JD và chi nhánh ACTIVE trong các tỉnh đó")
    @ApiResponse(responseCode = "400", description = "BAD_REQUEST: jobId hoặc companyId không phải UUID")
    @ApiResponse(responseCode = "401", description = "INVALID_SERVICE_KEY: thiếu hoặc sai khoá dịch vụ nội bộ")
    @ApiResponse(responseCode = "404", description = "NOT_FOUND: không có JD hoặc JD thuộc công ty khác")
    @GetMapping("/{jobId}/interview-branches")
    public InterviewBranchesResponse interviewBranches(
            @PathVariable("jobId") UUID jobId, @RequestParam("companyId") UUID companyId) {
        return jobContextService.interviewBranches(jobId, companyId);
    }

    @Operation(
            summary = "Ngữ cảnh JD cho nộp hồ sơ",
            description = "Vai trò: dịch vụ nội bộ (header X-Internal-Key), không dùng JWT. "
                    + "deadline là 00:00 ngày kế tiếp theo giờ Việt Nam; hrEmails chỉ gồm HR chưa bị khoá.")
    @ApiResponse(responseCode = "200", description = "Ngữ cảnh JD")
    @ApiResponse(responseCode = "400", description = "BAD_REQUEST: jobId không phải UUID")
    @ApiResponse(responseCode = "401", description = "INVALID_SERVICE_KEY: thiếu hoặc sai khoá dịch vụ nội bộ")
    @ApiResponse(responseCode = "404", description = "NOT_FOUND: không có JD")
    @ApiResponse(responseCode = "503", description = "EXTERNAL_UNAVAILABLE: identity-service không trả lời")
    @GetMapping("/{jobId}/application-context")
    public JobApplicationContextResponse applicationContext(@PathVariable UUID jobId) {
        return jobContextService.applicationContext(jobId);
    }

    @Operation(
            summary = "Danh sách kỹ năng yêu cầu của JD",
            description = "Vai trò: dịch vụ nội bộ (header X-Internal-Key), không dùng JWT. "
                    + "Chỉ trả về cho JD ở trạng thái APPROVED hoặc CLOSED (kể cả đã quá hạn nộp).")
    @ApiResponse(responseCode = "200", description = "Danh sách kỹ năng yêu cầu của JD")
    @ApiResponse(responseCode = "400", description = "BAD_REQUEST: jobId không phải UUID")
    @ApiResponse(responseCode = "401", description = "INVALID_SERVICE_KEY: thiếu hoặc sai khoá dịch vụ nội bộ")
    @ApiResponse(responseCode = "404", description = "NOT_FOUND: không có JD hoặc JD chưa được duyệt")
    @GetMapping("/{jobId}/skills")
    public JobSkillsResponse skills(@PathVariable UUID jobId) {
        return jobContextService.skillRequirements(jobId);
    }
}
