package com.rikkei.jobs.company.controller;

import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.config.security.principle.Roles;
import com.rikkei.jobs.company.dto.response.CandidateSearchResponse;
import com.rikkei.jobs.company.service.CandidateSourcingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** DN-03: tìm ứng viên công khai hợp với một JD. Chỉ hồ sơ đã công khai theo HS-05 mới xuất hiện. */
@Tag(name = "HR - Tìm ứng viên")
@RestController
@RequestMapping("/jobs/{jobId}/candidates")
@RequiredArgsConstructor
public class JobCandidateController {

    private final CandidateSourcingService sourcing;

    @GetMapping
    @PreAuthorize(Roles.HR)
    @Operation(summary = "Tìm ứng viên phù hợp với JD",
        description = "Vai trò: HR. Sắp theo điểm khớp giảm dần. minScore 0–100; skillIds lọc thô. "
            + "truncated=true khi tập ứng viên công khai vượt trần tính điểm; noSkills=true khi JD chưa có kỹ năng. "
            + "Không bao giờ trả email hay số điện thoại của ứng viên.")
    public CandidateSearchResponse search(@AuthenticationPrincipal AuthPrincipal actor,
        @PathVariable UUID jobId,
        @RequestParam(name = "minScore", required = false) Integer minScore,
        @RequestParam(name = "skillIds", required = false) List<UUID> skillIds,
        @RequestParam(name = "page", defaultValue = "1") int page,
        @RequestParam(name = "size", defaultValue = "20") int size,
        @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        return sourcing.search(actor.getUserId(), jobId, minScore, skillIds, page, size, authorization);
    }
}
