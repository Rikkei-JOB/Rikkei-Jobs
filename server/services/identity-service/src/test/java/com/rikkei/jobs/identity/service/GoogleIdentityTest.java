package com.rikkei.jobs.identity.service;

import com.rikkei.jobs.identity.config.exception.ApiException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

import static org.junit.jupiter.api.Assertions.*;

class GoogleIdentityTest {
    private static final String CLIENT = "test.apps.googleusercontent.com";
    private static final Instant NOW = Instant.parse("2026-12-01T00:00:00Z");
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final GoogleIdentity verifier = new GoogleIdentity(CLIENT, clock);

    private Jwt.Builder valid() {
        return Jwt.withTokenValue("fixture").header("alg", "RS256")
                .issuer("https://accounts.google.com").subject("subject")
                .audience(List.of(CLIENT)).issuedAt(NOW.minusSeconds(10)).expiresAt(NOW.plusSeconds(300))
                .claim("nonce", "test").claim("email_verified", true).claim("email", "HR@example.test");
    }

    @Test void validatesGoogleClaimsAndNonce() {
        assertEquals("hr@example.test", verifier.validate(valid().build(), "test").email());
        for (Jwt.Builder invalid : List.of(valid().issuer("https://other.test"), valid().audience(List.of("other")),
                valid().claim("azp", "other"), valid().claim("email_verified", false), valid().claim("nonce", "other"),
                valid().issuedAt(NOW.minusSeconds(301)), valid().expiresAt(NOW.minusSeconds(1)))) {
            assertThrows(ApiException.class, () -> verifier.validate(invalid.build(), "test"));
        }
    }

    @Test void rejectsUnconfiguredLoginAndInvalidTokens() {
        assertThrows(ApiException.class, () -> new GoogleIdentity("", clock).verify("bad", "a".repeat(32)));
        assertThrows(ApiException.class, () -> verifier.verify("bad", "a".repeat(32)));
        assertThrows(ApiException.class, () -> verifier.verify("bad", null));
    }
}
