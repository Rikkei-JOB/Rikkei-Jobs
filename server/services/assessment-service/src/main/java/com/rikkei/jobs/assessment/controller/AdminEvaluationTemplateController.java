package com.rikkei.jobs.assessment.controller;

import com.rikkei.jobs.assessment.dto.admin.AdminTemplateDtos.AdminTemplateView;
import com.rikkei.jobs.assessment.dto.admin.AdminTemplateDtos.DeleteTemplateResult;
import com.rikkei.jobs.assessment.dto.admin.AdminTemplateDtos.TemplateRequest;
import com.rikkei.jobs.assessment.service.admin.AdminTemplateService;
import com.rikkei.jobs.common.config.exception.BadRequestException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Qua gateway: {@code /api/v1/admin/evaluation-templates} (NT-12). Chỉ ADMIN; /admin/** còn bị chặn ở tầng URL
 * (common-core) nên vai trò khác nhận 403 trước khi đọc body. Mentor đọc mẫu đang bật ở GET /evaluation-templates.
 */
@Tag(name = "Quản trị mẫu phiếu đánh giá (NT-12)")
@RestController
@RequestMapping("/admin/evaluation-templates")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminEvaluationTemplateController {
    private final AdminTemplateService service;

    @Operation(summary = "Mọi mẫu phiếu kèm tiêu chí", description = "Gồm cả mẫu đã tắt; inUse = đã có phiếu dùng mẫu.")
    @GetMapping
    public List<AdminTemplateView> list() {
        return service.list();
    }

    @GetMapping("/{id}")
    public AdminTemplateView get(@PathVariable UUID id) {
        return service.get(id);
    }

    @Operation(summary = "Thêm mẫu phiếu", description = "1–50 tiêu chí, mỗi kỹ năng một tiêu chí; tên trùng trả 409.")
    @ApiResponse(responseCode = "503", description = "EXTERNAL_UNAVAILABLE: không ghi được lịch sử thay đổi, chưa lưu")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AdminTemplateView create(@Valid @RequestBody TemplateRequest request,
                                    @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        return service.create(request, authorization);
    }

    @Operation(summary = "Sửa mẫu phiếu", description = "Danh sách tiêu chí thay toàn bộ tiêu chí cũ. "
            + "Mẫu đã có phiếu: đổi tiêu chí hoặc bối cảnh trả 409.")
    @PutMapping("/{id}")
    public AdminTemplateView update(@PathVariable UUID id, @Valid @RequestBody TemplateRequest request,
                                    @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        return service.update(id, request, authorization);
    }

    @Operation(summary = "Xoá mẫu phiếu", description = "Chưa có phiếu thì xoá hẳn; đã có thì chỉ tắt.")
    @DeleteMapping("/{id}")
    public DeleteTemplateResult delete(@PathVariable UUID id, @RequestParam(required = false) String reason,
                                       @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        if (reason != null && reason.length() > 500) {
            throw new BadRequestException("Lý do tối đa 500 ký tự.");
        }
        return service.delete(id, reason, authorization);
    }
}
