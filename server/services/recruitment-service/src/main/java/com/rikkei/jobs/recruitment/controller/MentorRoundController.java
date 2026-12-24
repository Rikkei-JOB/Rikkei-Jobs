package com.rikkei.jobs.recruitment.controller;

import com.rikkei.jobs.common.config.exception.ForbiddenException;
import com.rikkei.jobs.common.config.security.principle.Roles;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/recruitment/mentor/rounds")
@PreAuthorize(Roles.MENTOR)
public class MentorRoundController {
    @GetMapping
    public void list() {
        throw unavailable();
    }

    @PutMapping("/{roundId}")
    public void update() {
        throw unavailable();
    }

    private ForbiddenException unavailable() {
        return new ForbiddenException("Mentor không có quyền truy cập vòng phỏng vấn.");
    }
}
