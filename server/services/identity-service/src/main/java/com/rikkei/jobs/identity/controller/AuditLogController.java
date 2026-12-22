package com.rikkei.jobs.identity.controller;

import com.rikkei.jobs.common.config.security.principle.Roles;
import com.rikkei.jobs.common.dto.response.PageResponse;
import com.rikkei.jobs.identity.dto.AuditLogDtos.AuditLogItem;
import com.rikkei.jobs.identity.service.AuditLogQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** NT-09: nhật ký thao tác của mọi service, qua gateway: /api/v1/admin/audit-logs. Chỉ ADMIN. */
@Tag(name = "Quản trị - Nhật ký thao tác")
@RestController
@RequestMapping("/admin/audit-logs")
@RequiredArgsConstructor
@PreAuthorize(Roles.ADMIN)
public class AuditLogController {
    private final AuditLogQueryService service;

    @Operation(summary = "Nhật ký thao tác (audit_logs)",
            description = "Vai trò: ADMIN. Mọi request POST/PUT/PATCH/DELETE của 8 service, mới nhất trước. "
                    + "Lọc theo userId, method, entity, entityId, khoảng ngày from–to (giờ Việt Nam, gồm cả hai đầu). "
                    + "Không lưu body request/response.")
    @ApiResponse(responseCode = "400", description = "BAD_REQUEST: phân trang sai, method lạ hoặc from sau to")
    @GetMapping
    public PageResponse<AuditLogItem> list(@RequestParam(required = false) UUID userId,
                                           @RequestParam(required = false) String method,
                                           @RequestParam(required = false) String entity,
                                           @RequestParam(required = false) String entityId,
                                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                           @RequestParam(defaultValue = "1") int page,
                                           @RequestParam(defaultValue = "20") int size) {
        return service.list(userId, method, entity, entityId, from, to, page, size);
    }
}
