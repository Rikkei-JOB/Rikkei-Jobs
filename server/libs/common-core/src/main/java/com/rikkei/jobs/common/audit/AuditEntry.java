package com.rikkei.jobs.common.audit;

import java.time.Instant;
import java.util.UUID;

/**
 * Một dòng của bảng {@code audit.audit_logs}.
 *
 * @param userId    người gọi (từ JWT), null khi chưa đăng nhập (ví dụ POST /auth/login)
 * @param action    method và mẫu route, ví dụ {@code POST /jobs/{jobId}/invite/{candidateId}}
 * @param entity    loại đối tượng suy ra từ route, ví dụ {@code jobs}
 * @param entityId  id đối tượng: biến đường dẫn, hoặc {@code id} trong response khi tạo mới
 * @param data      JSON: service, mã trả về, đường dẫn, query (đã che token/mật khẩu), biến đường dẫn, vai trò, thời gian xử lý
 * @param ip        IP người gọi (X-Forwarded-For đầu tiên)
 * @param createdAt thời điểm
 */
public record AuditEntry(UUID userId, String action, String entity, String entityId, String data, String ip,
                         Instant createdAt) {
}
