package com.rikkei.jobs.profile.controller;

import com.rikkei.jobs.profile.dto.admin.AdminDtos.ScoreWeightsView;
import com.rikkei.jobs.profile.service.admin.ScoreWeightService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Cấu hình do ADMIN đặt ở NT-12, mở cho DG-03 đọc trọng số. Service khác gọi qua API này, không đọc thẳng bảng.
 * Mẫu phiếu đánh giá do assessment-service (DG-01) phục vụ ở GET /evaluation-templates.
 */
@Tag(name = "Cấu hình đánh giá (NT-12)")
@RestController
@PreAuthorize("hasAnyRole('MENTOR','STAFF','ADMIN')")
@RequiredArgsConstructor
public class EvaluationConfigController {
    private final ScoreWeightService weights;

    @Operation(summary = "Trọng số nguồn điểm hiện hành (DG-03)")
    @GetMapping("/score-weights")
    public ScoreWeightsView weights() {
        return weights.get();
    }

}
