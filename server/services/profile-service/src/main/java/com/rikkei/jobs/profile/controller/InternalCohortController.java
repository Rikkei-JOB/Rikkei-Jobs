package com.rikkei.jobs.profile.controller;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Endpoint nội bộ trả cohort (tên, lớp, khoá) của ứng viên cho learning-service (DT-04).
 * Không dùng JWT; khoá nội bộ X-Internal-Key là lớp bảo vệ duy nhất.
 */
@RestController
public class InternalCohortController {
    private final JdbcTemplate jdbc;
    private final byte[] serviceKey;

    public InternalCohortController(JdbcTemplate jdbc,
        @Value("${app.profile.internal-service-key:}") String serviceKey) {
        this.jdbc = jdbc;
        this.serviceKey = serviceKey.getBytes(StandardCharsets.UTF_8);
    }

    public record CohortResponse(String fullName, String classCode, String courseName) {}

    @GetMapping("/internal/profiles/{userId}/cohort")
    public CohortResponse cohort(@PathVariable UUID userId,
        @RequestHeader(value = "X-Internal-Key", required = false) String key) {
        // Khoá cấu hình rỗng thì từ chối tất cả; so sánh thời gian hằng số.
        if (serviceKey.length == 0 || key == null
            || !MessageDigest.isEqual(serviceKey, key.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid internal service key");
        }
        List<CohortResponse> rows = jdbc.query("""
            SELECT full_name, class_code, course_name FROM profile.candidate_profiles WHERE user_id = ?
            """, (rs, row) -> new CohortResponse(rs.getString("full_name"),
            rs.getString("class_code"), rs.getString("course_name")), userId);
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy hồ sơ ứng viên");
        }
        return rows.getFirst();
    }
}
