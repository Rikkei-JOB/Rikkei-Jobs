package com.rikkei.jobs.common.audit;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.util.ContentCachingResponseWrapper;

/**
 * NT-09: middleware ghi mọi request POST/PUT/PATCH/DELETE vào {@code audit.audit_logs}.
 *
 * <ul>
 *   <li>Đứng sau Spring Security (order 0 &gt; -100) để biết người gọi. Request bị chặn ngay ở bước xác thực
 *       (token sai → 401) không tới đây nên không ghi.</li>
 *   <li>Không lưu body request/response: body có thể chứa mật khẩu, email, số điện thoại. Chỉ đọc trường {@code id}
 *       của response khi tạo mới để biết id đối tượng vừa tạo.</li>
 *   <li>Bỏ qua {@code /internal/**} (service gọi nhau), {@code /actuator/**} và {@code /error}.</li>
 *   <li>Các bảng nhật ký riêng của module (ai_logs, change_logs, contact_access_logs, application_status_history) giữ nguyên.</li>
 * </ul>
 */
@Slf4j
public class AuditLogFilter extends OncePerRequestFilter implements Ordered {

    static final Set<String> METHODS = Set.of("POST", "PUT", "PATCH", "DELETE");
    private static final List<String> SKIPPED_PREFIXES = List.of("/internal/", "/actuator", "/error");
    private static final int MAX_BODY_FOR_ID = 64 * 1024;
    private static final Pattern SECRET_QUERY =
            Pattern.compile("(?i)((?:token|password|passwd|secret|key|ticket|code)[^=&]*=)[^&]*");

    private final AuditLogWriter writer;
    private final ObjectMapper json;
    private final String service;
    private final Clock clock;

    public AuditLogFilter(AuditLogWriter writer, ObjectMapper json, String service) {
        this(writer, json, service, Clock.systemUTC());
    }

    AuditLogFilter(AuditLogWriter writer, ObjectMapper json, String service, Clock clock) {
        this.writer = writer;
        this.json = json;
        this.service = service;
        this.clock = clock;
    }

    @Override
    public int getOrder() {
        return 0;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!METHODS.contains(request.getMethod())) {
            return true;
        }
        String uri = request.getRequestURI();
        return SKIPPED_PREFIXES.stream().anyMatch(uri::startsWith);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long started = System.nanoTime();
        ContentCachingResponseWrapper caching = "POST".equals(request.getMethod())
                ? new ContentCachingResponseWrapper(response) : null;
        HttpServletResponse target = caching != null ? caching : response;
        boolean failed = true;
        try {
            chain.doFilter(request, target);
            failed = false;
        } finally {
            try {
                record(request, failed ? 500 : target.getStatus(), caching, started);
            } catch (RuntimeException e) {
                log.debug("Bỏ qua audit_logs cho {} {}: {}", request.getMethod(), request.getRequestURI(), e.toString());
            }
            if (caching != null) {
                caching.copyBodyToResponse();
            }
        }
    }

    private void record(HttpServletRequest request, int status, ContentCachingResponseWrapper caching, long started) {
        Object patternAttr = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        String pattern = patternAttr instanceof String p ? p : request.getRequestURI();
        Map<String, String> vars = pathVariables(request);
        String createdId = status < 300 ? createdId(caching) : null;
        String[] entity = entityOf(request.getMethod(), pattern, vars, createdId);

        AuthPrincipal principal = principal();
        ObjectNode data = json.createObjectNode()
                .put("service", service)
                .put("status", status)
                .put("path", request.getRequestURI());
        String query = maskQuery(request.getQueryString());
        if (query != null) {
            data.put("query", limit(query, 500));
        }
        if (!vars.isEmpty()) {
            data.set("pathVariables", json.valueToTree(vars));
        }
        if (principal != null && principal.getRole() != null) {
            data.put("role", principal.getRole().name());
        }
        data.put("durationMs", (System.nanoTime() - started) / 1_000_000);
        String userAgent = request.getHeader("User-Agent");
        if (userAgent != null) {
            data.put("userAgent", limit(userAgent, 200));
        }

        writer.submit(new AuditEntry(
                principal != null ? principal.getUserId() : null,
                limit(request.getMethod() + " " + pattern, 255),
                entity[0] == null ? null : limit(entity[0], 100),
                entity[1] == null ? null : limit(entity[1], 100),
                data.toString(),
                limit(clientIp(request), 64),
                clock.instant()));
    }

    private static AuthPrincipal principal() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getPrincipal() instanceof AuthPrincipal p ? p : null;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String> pathVariables(HttpServletRequest request) {
        Object vars = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        return vars instanceof Map<?, ?> m ? (Map<String, String>) m : Map.of();
    }

    private String createdId(ContentCachingResponseWrapper caching) {
        if (caching == null || caching.getContentSize() == 0 || caching.getContentSize() > MAX_BODY_FOR_ID) {
            return null;
        }
        String type = caching.getContentType();
        if (type == null || !type.toLowerCase().contains("json")) {
            return null;
        }
        try {
            JsonNode id = json.readTree(caching.getContentAsByteArray()).get("id");
            return id != null && id.isValueNode() && !id.isNull() ? id.asText() : null;
        } catch (IOException e) {
            return null;
        }
    }

    /**
     * Suy ra loại và id đối tượng từ mẫu route.
     * <ul>
     *   <li>POST vào một tập hợp ({@code /jobs}, {@code /jobs/{jobId}/rounds}) mà response có {@code id}: loại là đoạn cuối, id là id mới.</li>
     *   <li>Có biến đường dẫn: loại là đoạn tĩnh đứng ngay trước biến cuối cùng, id là giá trị biến đó
     *       ({@code /admin/users/{id}/lock} → users, {@code /jobs/{jobId}/shortlist/{candidateId}} → shortlist).</li>
     *   <li>Còn lại: đoạn tĩnh cuối, bỏ qua "me" ({@code /profiles/me} → profiles).</li>
     * </ul>
     */
    static String[] entityOf(String method, String pattern, Map<String, String> vars, String createdId) {
        List<String> segments = new ArrayList<>();
        for (String s : pattern.split("/")) {
            if (!s.isBlank()) {
                segments.add(s);
            }
        }
        if (segments.isEmpty()) {
            return new String[] {null, createdId};
        }
        String last = segments.get(segments.size() - 1);
        if ("POST".equals(method) && !isVariable(last) && createdId != null && !"me".equals(last)) {
            return new String[] {last, createdId};
        }
        for (int i = segments.size() - 1; i >= 0; i--) {
            if (isVariable(segments.get(i))) {
                String name = segments.get(i).substring(1, segments.get(i).length() - 1).split(":")[0];
                for (int j = i - 1; j >= 0; j--) {
                    if (!isVariable(segments.get(j))) {
                        return new String[] {segments.get(j), vars.get(name)};
                    }
                }
                return new String[] {null, vars.get(name)};
            }
        }
        for (int i = segments.size() - 1; i >= 0; i--) {
            if (!"me".equals(segments.get(i))) {
                return new String[] {segments.get(i), createdId};
            }
        }
        return new String[] {null, createdId};
    }

    private static boolean isVariable(String segment) {
        return segment.startsWith("{") && segment.endsWith("}");
    }

    static String maskQuery(String query) {
        return query == null ? null : SECRET_QUERY.matcher(query).replaceAll("$1***");
    }

    static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        String real = request.getHeader("X-Real-IP");
        return real != null && !real.isBlank() ? real.trim() : request.getRemoteAddr();
    }

    private static String limit(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
