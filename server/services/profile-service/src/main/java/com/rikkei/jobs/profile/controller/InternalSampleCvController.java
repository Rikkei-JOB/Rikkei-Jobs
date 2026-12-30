package com.rikkei.jobs.profile.controller;

import com.rikkei.jobs.profile.service.CvPdfRenderer;
import com.rikkei.jobs.profile.service.CvService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class InternalSampleCvController {
    private final CvService service;
    private final CvPdfRenderer renderer;
    private final JdbcTemplate jdbc;
    private final boolean enabled;
    private final String key;

    public InternalSampleCvController(CvService service, CvPdfRenderer renderer, JdbcTemplate jdbc,
            @Value("${sample.data.enabled:false}") boolean enabled,
            @Value("${app.profile.internal-service-key:}") String key) {
        this.service = service;
        this.renderer = renderer;
        this.jdbc = jdbc;
        this.enabled = enabled;
        this.key = key;
    }

    @GetMapping("/internal/samples/owners/{owner}/cvs/{id}/pdf")
    public ResponseEntity<byte[]> pdf(@PathVariable UUID owner, @PathVariable UUID id,
            @RequestHeader(value = "X-Internal-Key", required = false) String supplied) {
        if (!enabled) return ResponseEntity.notFound().build();
        if (key.isBlank() || supplied == null || !MessageDigest.isEqual(
                key.getBytes(StandardCharsets.UTF_8), supplied.getBytes(StandardCharsets.UTF_8))) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        Boolean registered = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM sample_data.profile_delivery
                    WHERE owner_id=? AND cv_id=?)
                AND EXISTS (SELECT 1 FROM profile.cvs WHERE user_id=? AND id=?)
                """, Boolean.class, owner.toString(), id.toString(), owner, id);
        if (!Boolean.TRUE.equals(registered)) return ResponseEntity.notFound().build();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_PDF)
                .body(renderer.render(service.render(owner, id)));
    }
}
