package com.rikkei.jobs.assessment.controller;

import com.rikkei.jobs.assessment.dto.response.TemplateResponse;
import com.rikkei.jobs.assessment.entity.EvaluationContext;
import com.rikkei.jobs.assessment.service.TemplateService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Qua gateway: {@code GET /api/v1/evaluation-templates} (DG-01).
 * Trả danh sách mẫu phiếu đánh giá đang hoạt động kèm các tiêu chí.
 */
@Tag(name = "Mẫu phiếu đánh giá")
@RestController
@RequestMapping("/evaluation-templates")
@RequiredArgsConstructor
public class EvaluationTemplateController {

    private final TemplateService templateService;

    @Operation(
            summary = "Danh sách mẫu phiếu đánh giá",
            description = "Vai trò: MENTOR, ADMIN. Chỉ trả các mẫu phiếu có active = true kèm danh sách tiêu chí; "
                    + "lọc tuỳ chọn theo position (khớp chính xác) và context (INTERNSHIP hoặc INTERVIEW).")
    @ApiResponse(responseCode = "200", description = "Danh sách mẫu phiếu đánh giá đang hoạt động kèm tiêu chí")
    @ApiResponse(responseCode = "400", description = "BAD_REQUEST: tham số context không đúng định dạng")
    @ApiResponse(responseCode = "401", description = "UNAUTHORIZED: thiếu hoặc sai token")
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: vai trò không được gọi API này")
    @GetMapping
    @PreAuthorize("hasAnyRole('MENTOR','ADMIN')")
    public List<TemplateResponse> listTemplates(
            @RequestParam(required = false) String position,
            @RequestParam(required = false) EvaluationContext context) {
        return templateService.listTemplates(position, context);
    }
}
