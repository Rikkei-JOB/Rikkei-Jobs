package com.rikkei.jobs.common.config.security.jwt;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Khoá phải trùng identity-service (cùng JWT_SECRET, HS256). */
@Getter
@Setter
@ConfigurationProperties(prefix = "app.jwt")
public class JwtProperties {
    private String secret;

    // Existing environments may still specify the legacy eight-hour lifetime.
    public void setExpirationMs(long value) {
        expirationMs = Math.min(value, 900_000L);
    }

    private long expirationMs = 15 * 60 * 1000L;
}
