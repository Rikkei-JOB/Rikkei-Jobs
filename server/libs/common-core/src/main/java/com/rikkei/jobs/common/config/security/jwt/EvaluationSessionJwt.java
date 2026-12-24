package com.rikkei.jobs.common.config.security.jwt;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import javax.crypto.SecretKey;

public final class EvaluationSessionJwt {
    private static final String AUDIENCE = "assessment-evaluation-link";

    private final SecretKey signingKey;

    public EvaluationSessionJwt(String secret) {
        signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    public record Session(UUID mentorId, UUID evaluationId, UUID linkId, Instant expiresAt) {}

    public String issue(Session session, Instant now) {
        return Jwts.builder()
                .subject(session.mentorId().toString())
                .audience().add(AUDIENCE).and()
                .claim("evaluationId", session.evaluationId().toString())
                .claim("linkId", session.linkId().toString())
                .issuedAt(Date.from(now))
                .expiration(Date.from(session.expiresAt()))
                .signWith(signingKey)
                .compact();
    }

    public Session verify(String token) {
        var claims = Jwts.parser().verifyWith(signingKey).requireAudience(AUDIENCE)
                .build().parseSignedClaims(token).getPayload();
        return new Session(UUID.fromString(claims.getSubject()),
                UUID.fromString(claims.get("evaluationId", String.class)),
                UUID.fromString(claims.get("linkId", String.class)), claims.getExpiration().toInstant());
    }
}
