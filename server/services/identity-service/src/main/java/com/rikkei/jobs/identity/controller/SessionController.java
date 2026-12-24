package com.rikkei.jobs.identity.controller;

import com.rikkei.jobs.common.config.security.jwt.JwtProperties;
import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.identity.service.SessionService;
import com.rikkei.jobs.identity.service.SessionService.Grant;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.UUID;

@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class SessionController {
    static final String ACCESS = "__Host-rikkei";
    static final String REFRESH = "__Host-rikkei-refresh";
    private final SessionService sessions;
    private final JwtProperties properties;

    private static void cookie(HttpHeaders headers, String name, String value, Duration ttl) {
        headers.add(HttpHeaders.SET_COOKIE, ResponseCookie.from(name, value).secure(true).httpOnly(true)
                .sameSite("Lax").path("/").maxAge(ttl).build().toString());
    }

    void write(HttpHeaders headers, Grant grant) {
        headers.setCacheControl("no-store");
        if (grant.web()) {
            Duration ttl = Duration.ofMillis(properties.getExpirationMs());
            cookie(headers, ACCESS, grant.reference() + "." + grant.access(),
                    ttl.compareTo(grant.remaining()) > 0 ? grant.remaining() : ttl);
        }
        cookie(headers, REFRESH, grant.refresh(), grant.remaining());
    }

    // The matching Authorization header is mandatory. A browser cookie alone never suffices.
    private UUID sessionId(String bearer, String credential) {
        if (bearer == null || credential == null || !bearer.matches("Bearer (web|api)-[a-f0-9-]{36}")
                || !credential.startsWith(bearer.substring(7) + ".") || credential.length() != 84) return null;
        try {
            return UUID.fromString(bearer.substring(11));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public record Refreshed(String accessToken) {}

    @PostMapping("/refresh")
    @Operation(summary = "Rotate the HttpOnly refresh cookie using the matching Bearer session reference")
    public ResponseEntity<Refreshed> refresh(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String bearer,
            @CookieValue(value = REFRESH, required = false) String credential) {
        UUID id = sessionId(bearer, credential);
        if (id == null) return ResponseEntity.status(401).build();
        Grant grant;
        try {
            grant = sessions.rotate(id, credential);
        } catch (SessionService.TooFrequent e) {
            return ResponseEntity.status(429).header(HttpHeaders.RETRY_AFTER, "60").build();
        }
        if (grant == null) return ResponseEntity.status(401).build();
        HttpHeaders headers = new HttpHeaders();
        write(headers, grant);
        return ResponseEntity.ok().headers(headers).body(new Refreshed(grant.web() ? grant.reference() : grant.access()));
    }

    @PostMapping("/logout")
    @Operation(summary = "Revoke the current device session and expire both browser cookies")
    public ResponseEntity<Void> logout(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String bearer,
            @CookieValue(value = REFRESH, required = false) String credential,
            @AuthenticationPrincipal AuthPrincipal principal, HttpServletRequest request) {
        UUID id = sessionId(bearer, credential);
        if (id != null) {
            sessions.logout(id, credential);
        } else if (principal != null && request.getAttribute("sessionId") instanceof UUID sid) {
            sessions.logoutAccess(sid, principal.getUserId());
        } else {
            return ResponseEntity.status(401).build();
        }
        HttpHeaders headers = new HttpHeaders();
        headers.setCacheControl("no-store");
        cookie(headers, ACCESS, "", Duration.ZERO);
        cookie(headers, REFRESH, "", Duration.ZERO);
        return ResponseEntity.noContent().headers(headers).build();
    }
}
