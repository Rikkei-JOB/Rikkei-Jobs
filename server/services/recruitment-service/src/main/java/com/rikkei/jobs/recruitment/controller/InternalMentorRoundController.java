package com.rikkei.jobs.recruitment.controller;

import com.rikkei.jobs.common.config.exception.ForbiddenException;
import com.rikkei.jobs.common.config.security.principle.Roles;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Từ chối các caller cũ từng lấy vòng phỏng vấn cho Mentor. */
@RestController
public class InternalMentorRoundController {
    private final String key;

    public InternalMentorRoundController(
        @Value("${app.recruitment.internal-service-key:}") String key) {
        this.key = key;
    }

    @GetMapping("/internal/mentor-rounds")
    @PreAuthorize(Roles.MENTOR)
    public void list(
        @RequestHeader(value = "X-Internal-Key", required = false) String provided) {
        if (key == null || key.isBlank() || provided == null || !MessageDigest.isEqual(
            key.getBytes(StandardCharsets.UTF_8), provided.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid internal service key");
        }
        throw new ForbiddenException("Mentor không có quyền truy cập vòng phỏng vấn.");
    }
}
