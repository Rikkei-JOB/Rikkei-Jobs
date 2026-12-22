package com.rikkei.jobs.identity.dto;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.UUID;

/** NT-09: xem nhật ký thao tác (ADMIN): GET /admin/audit-logs. */
public final class AuditLogDtos {
    private AuditLogDtos() { }

    /**
     * Một dòng audit_logs, kèm email và họ tên người thao tác (null khi chưa đăng nhập hoặc tài khoản đã bị xoá).
     * data: service, status, path, query (đã che token/mật khẩu), pathVariables, role, durationMs, userAgent.
     */
    public record AuditLogItem(long id, UUID userId, String userEmail, String userName, String action, String entity,
                               String entityId, JsonNode data, String ip, Instant createdAt) { }
}
