package com.rikkei.jobs.profile.controller;

import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.config.security.principle.Roles;
import com.rikkei.jobs.profile.service.ProfileFileService;
import com.rikkei.jobs.profile.service.ProfileFileService.UploadedCvSummary;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController @RequestMapping("/profile/uploaded-cvs") @RequiredArgsConstructor
@PreAuthorize(Roles.CANDIDATE)
public class UploadedCvController {
    private final ProfileFileService files;

    @GetMapping
    public ResponseEntity<List<UploadedCvSummary>> list(@AuthenticationPrincipal AuthPrincipal p) {
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "private, no-store").body(files.listCvs(p.getUserId()));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<UploadedCvSummary> upload(@AuthenticationPrincipal AuthPrincipal p, @RequestPart("file") MultipartFile file) {
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.CACHE_CONTROL, "private, no-store")
            .body(files.uploadCv(p.getUserId(), file));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal AuthPrincipal p, @PathVariable UUID id) {
        files.deleteCv(p.getUserId(), id);
        return ResponseEntity.noContent().header(HttpHeaders.CACHE_CONTROL, "private, no-store").build();
    }
}
