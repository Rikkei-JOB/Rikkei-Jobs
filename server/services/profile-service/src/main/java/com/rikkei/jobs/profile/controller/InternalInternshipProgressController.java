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
    private final com.rikkei.jobs.profile.service.InternshipDetailService details;
    public InternalInternshipProgressController(InternshipProgressService service, com.rikkei.jobs.profile.service.InternshipDetailService details,
        @Value("${app.profile.internal-service-key:}") String key) {
        this.service=service; this.key=key; this.details=details;
    }
    public record DetailLookup(@jakarta.validation.constraints.NotNull java.util.UUID userId,@jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max=100) String batchId,int page,int size){}
    public record DetailResult(boolean available,com.rikkei.jobs.profile.dto.InternshipDetailResponse detail){}
    @PostMapping("/detail")
    public DetailResult detail(@RequestHeader(value="X-Internal-Key",required=false) String provided,@Valid @RequestBody DetailLookup input){
        if(key.isBlank()||provided==null||!MessageDigest.isEqual(key.getBytes(StandardCharsets.UTF_8),provided.getBytes(StandardCharsets.UTF_8)))throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Invalid internal service key");
        var result=details.forPlacement(input.userId(),input.batchId(),input.page(),input.size());return new DetailResult(result.isPresent(),result.orElse(null));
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
