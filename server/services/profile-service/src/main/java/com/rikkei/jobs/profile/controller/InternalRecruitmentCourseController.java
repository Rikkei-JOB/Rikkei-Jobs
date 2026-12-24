package com.rikkei.jobs.profile.controller;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/internal/profiles/recruitment-course")
public class InternalRecruitmentCourseController {
    private final JdbcTemplate jdbc;
    private final byte[] serviceKey;

    public InternalRecruitmentCourseController(JdbcTemplate jdbc,
        @Value("${app.profile.internal-service-key:}") String serviceKey) {
        this.jdbc = jdbc;
        this.serviceKey = serviceKey.getBytes(StandardCharsets.UTF_8);
    }

    public record CourseMembers(List<UUID> userIds) {}

    @GetMapping
    public CourseMembers members(@RequestParam String courseName,
        @RequestHeader(value = "X-Internal-Key", required = false) String key) {
        if (serviceKey.length == 0 || key == null
            || !MessageDigest.isEqual(serviceKey, key.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid internal service key");
        }
        return new CourseMembers(jdbc.query("""
            SELECT user_id FROM profile.candidate_profiles WHERE lower(trim(course_name)) = lower(?)
            """, (rs, row) -> rs.getObject("user_id", UUID.class), courseName.strip()));
    }
}
