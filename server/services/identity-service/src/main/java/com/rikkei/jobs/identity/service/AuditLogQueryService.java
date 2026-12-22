package com.rikkei.jobs.identity.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.TextNode;
import com.rikkei.jobs.common.audit.AuditLogWriter;
import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.common.dto.response.PageResponse;
import com.rikkei.jobs.identity.dto.AuditLogDtos.AuditLogItem;
import java.io.IOException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * NT-09: đọc bảng dùng chung {@code audit.audit_logs} (mọi service ghi qua common-core) cho màn quản trị.
 * identity-service đọc vì nó giữ bảng users để hiện email/họ tên người thao tác.
 */
@Service
@RequiredArgsConstructor
public class AuditLogQueryService {

    private static final Set<String> METHODS = Set.of("POST", "PUT", "PATCH", "DELETE");
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final int MAX_SIZE = 100;
    /** Đủ cho trang cuối của mọi bộ lọc hợp lý; chặn OFFSET khổng lồ (BUG-03 của NT-08). */
    private static final long MAX_OFFSET = 100_000;

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    public PageResponse<AuditLogItem> list(UUID userId, String method, String entity, String entityId,
                                           LocalDate from, LocalDate to, int page, int size) {
        if (page < 1 || size < 1 || size > MAX_SIZE || (long) (page - 1) * size > MAX_OFFSET) {
            throw new BadRequestException("page bắt đầu từ 1, size từ 1 đến " + MAX_SIZE);
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw new BadRequestException("from phải trước hoặc bằng to");
        }
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if (userId != null) {
            where.append(" AND a.user_id = ?");
            args.add(userId);
        }
        if (method != null && !method.isBlank()) {
            String m = method.trim().toUpperCase(Locale.ROOT);
            if (!METHODS.contains(m)) {
                throw new BadRequestException("method là POST, PUT, PATCH hoặc DELETE");
            }
            where.append(" AND a.action LIKE ?");
            args.add(m + " %");
        }
        if (entity != null && !entity.isBlank()) {
            where.append(" AND a.entity = ?");
            args.add(entity.trim());
        }
        if (entityId != null && !entityId.isBlank()) {
            where.append(" AND a.entity_id = ?");
            args.add(entityId.trim());
        }
        if (from != null) {
            where.append(" AND a.created_at >= ?");
            args.add(Timestamp.from(from.atStartOfDay(ZONE).toInstant()));
        }
        if (to != null) {
            where.append(" AND a.created_at < ?");
            args.add(Timestamp.from(to.plusDays(1).atStartOfDay(ZONE).toInstant()));
        }

        String table = AuditLogWriter.TABLE + " a";
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM " + table + where, Long.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(size);
        pageArgs.add((long) (page - 1) * size);
        List<AuditLogItem> items = jdbc.query(
                "SELECT a.id, a.user_id, u.email, u.full_name, a.action, a.entity, a.entity_id, a.data, a.ip, a.created_at"
                        + " FROM " + table + " LEFT JOIN users u ON u.id = a.user_id" + where
                        + " ORDER BY a.created_at DESC, a.id DESC LIMIT ? OFFSET ?",
                (rs, n) -> row(rs), pageArgs.toArray());
        return new PageResponse<>(items, total == null ? 0 : total, page, size);
    }

    private AuditLogItem row(ResultSet rs) throws SQLException {
        Object user = rs.getObject("user_id");
        OffsetDateTime created = rs.getObject("created_at", OffsetDateTime.class);
        return new AuditLogItem(rs.getLong("id"),
                user == null ? null : UUID.fromString(user.toString()),
                rs.getString("email"), rs.getString("full_name"), rs.getString("action"),
                rs.getString("entity"), rs.getString("entity_id"), data(rs.getString("data")),
                rs.getString("ip"), created == null ? null : created.toInstant());
    }

    private JsonNode data(String raw) {
        if (raw == null) {
            return null;
        }
        try {
            return json.readTree(raw);
        } catch (IOException e) {
            return TextNode.valueOf(raw);
        }
    }
}
