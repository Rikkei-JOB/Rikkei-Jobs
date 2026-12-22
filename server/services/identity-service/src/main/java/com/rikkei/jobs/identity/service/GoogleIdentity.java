package com.rikkei.jobs.identity.service;

import com.rikkei.jobs.identity.config.exception.ApiException;
import com.rikkei.jobs.identity.config.exception.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.Locale;

@Component
public class GoogleIdentity {
    public record Account(String email, String subject) {}

    private final String clientId;
    private final Clock clock;
    private final JwtDecoder decoder;

    public GoogleIdentity(@Value("${GOOGLE_LOGIN_CLIENT_ID:}") String clientId, Clock clock) {
        this.clientId = clientId.trim();
        this.clock = clock;
        this.decoder = NimbusJwtDecoder.withJwkSetUri("https://www.googleapis.com/oauth2/v3/certs").build();
    }

    public String clientId() {
        return clientId.matches("[a-z0-9-]+\\.apps\\.googleusercontent\\.com") ? clientId : "";
    }

    public Account verify(String credential, String nonce) {
        if (clientId().isEmpty() || nonce == null || !nonce.matches("[a-f0-9]{32}")) throw denied();
        try {
            return validate(decoder.decode(credential), nonce);
        } catch (JwtException | IllegalArgumentException ex) {
            throw denied();
        }
    }

    Account validate(Jwt jwt, String nonce) {
        Instant now = clock.instant();
        String email = jwt.getClaimAsString("email");
        String subject = jwt.getSubject();
        String issuer = jwt.getClaimAsString("iss");
        if (!"https://accounts.google.com".equals(issuer)
                || jwt.getAudience() == null || !jwt.getAudience().contains(clientId)
                || (jwt.hasClaim("azp") && !clientId.equals(jwt.getClaimAsString("azp")))
                || jwt.getExpiresAt() == null || !jwt.getExpiresAt().isAfter(now)
                || jwt.getIssuedAt() == null || jwt.getIssuedAt().isBefore(now.minusSeconds(300))
                || jwt.getIssuedAt().isAfter(now.plusSeconds(30))
                || !nonce.equals(jwt.getClaimAsString("nonce"))
                || !Boolean.TRUE.equals(jwt.getClaims().get("email_verified"))
                || email == null || !email.contains("@") || email.length() > 255
                || subject == null || subject.isBlank() || subject.length() > 255) throw denied();
        return new Account(email.toLowerCase(Locale.ROOT), subject);
    }

    private ApiException denied() {
        return new ApiException(ErrorCode.UNAUTHORIZED, "Không xác minh được Google. Hãy chọn lại tài khoản.");
    }
}
