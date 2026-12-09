package com.rikkei.jobs.profile.controller;

import com.rikkei.jobs.profile.dto.InternshipProgressDtos.*;
import com.rikkei.jobs.profile.service.InternshipProgressService;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/internal/internships")
public class InternalInternshipProgressController {
    private final InternshipProgressService service;
    private final String key;
    public InternalInternshipProgressController(InternshipProgressService service,
        @Value("${app.profile.internal-service-key:}") String key) {
        this.service=service; this.key=key;
    }
    @PostMapping("/progress")
    public Result lookup(@RequestHeader(value="X-Internal-Key",required=false) String provided,
                         @Valid @RequestBody Lookup input) {
        if (key.isBlank() || provided == null || !MessageDigest.isEqual(
                key.getBytes(StandardCharsets.UTF_8),provided.getBytes(StandardCharsets.UTF_8)))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Invalid internal service key");
        return new Result(service.lookup(input.items()));
    }
}
