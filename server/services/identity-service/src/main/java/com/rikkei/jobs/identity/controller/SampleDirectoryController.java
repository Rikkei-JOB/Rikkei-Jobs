package com.rikkei.jobs.identity.controller;

import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.identity.service.SampleDirectory;
import com.rikkei.jobs.identity.service.SampleDirectory.SamplePage;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@ConditionalOnProperty(name = {"app.lms.dev-tickets.enabled", "LMS_SAMPLE_ENABLED", "LMS_SAMPLE_DEV_TICKETS"},
        havingValue = "true")
public class SampleDirectoryController {
    private final SampleDirectory directory;

    @GetMapping("/auth/dev/sample-users")
    public SamplePage users(@RequestParam(defaultValue = "") String q,
                            @RequestParam(defaultValue = "") String role,
                            @RequestParam(defaultValue = "") String scenario,
                            @RequestParam(defaultValue = "0") int page,
                            @RequestParam(defaultValue = "20") int size) {
        if (q.length() > 100 || role.length() > 100 || scenario.length() > 100
                || page < 0 || page > 999999 || size < 1 || size > 100) {
            throw new BadRequestException("Tham số tìm kiếm không hợp lệ.");
        }
        return directory.search(q.trim(), role.trim(), scenario.trim(), page, size);
    }
}
