package com.rikkei.jobs.common.config.security.jwt;

import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.config.security.principle.Role;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.UnsupportedJwtException;
import io.jsonwebtoken.security.Keys;
import io.jsonwebtoken.security.SignatureException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.UUID;

@Slf4j
public class JwtUtils {
    private final SecretKey key;
    private final long jwtExpirationMs;

    private final SessionVerifier sessions;

    public int sessionStatus(String token) {
        return sessions.status(token);
    }

    public JwtUtils(JwtProperties properties) {
        this(properties, token -> 204);
    }

    public JwtUtils(JwtProperties properties, SessionVerifier sessions) {
        this.sessions = sessions;
        if (properties.getSecret() == null
                || properties.getSecret().getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("app.jwt.secret (JWT_SECRET) phải được cấu hình và dài ít nhất 32 byte");
        }
        this.key = Keys.hmacShaKeyFor(properties.getSecret().getBytes(StandardCharsets.UTF_8));
        this.jwtExpirationMs = properties.getExpirationMs();
    }

    public static final String MUST_CHANGE_PASSWORD_CLAIM = "mustChangePassword";

    public String generateJwtToken(UUID userId, Role role, UUID companyId) {
        return generateJwtToken(userId, role, companyId, false);
    }

    /**
     * Token của tài khoản đang bị bắt đổi mật khẩu mang claim mustChangePassword=true; mọi service đọc claim này
     * và trả 403 MUST_CHANGE_PASSWORD. Đổi mật khẩu xong, identity-service cấp token mới không có claim.
     */
    public String generateJwtToken(UUID userId, Role role, UUID companyId, boolean mustChangePassword) {
        return generateJwtToken(userId, role, companyId, mustChangePassword, 0);
    }

    public String generateJwtToken(UUID userId, Role role, UUID companyId, boolean mustChangePassword, long version) {
        return generateJwtToken(userId, role, companyId, mustChangePassword, version, null);
    }

    public String generateJwtToken(UUID userId, Role role, UUID companyId, boolean mustChangePassword,
                                   long version, UUID sessionId) {
        Date now = new Date();
        var builder = Jwts.builder()
                .subject(userId.toString())
                .claim("role", role.name())
                .claim("sessionVersion", version)
                .issuedAt(now)
                .expiration(new Date(now.getTime() + jwtExpirationMs));
        if (sessionId != null) builder.claim("sid", sessionId.toString()).id(UUID.randomUUID().toString());
        if (companyId != null) {
            builder.claim("companyId", companyId.toString());
        }
        if (mustChangePassword) {
            builder.claim(MUST_CHANGE_PASSWORD_CLAIM, true);
        }
        return builder.signWith(key).compact();
    }

    /** Chỉ gọi sau khi {@link #validateJwtToken} trả về true. */
    public AuthPrincipal getPrincipalFromJwtToken(String token) {
        Claims claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
        String companyId = claims.get("companyId", String.class);
        return new AuthPrincipal(
                UUID.fromString(claims.getSubject()),
                Role.valueOf(claims.get("role", String.class)),
                companyId == null ? null : UUID.fromString(companyId),
                Boolean.TRUE.equals(claims.get(MUST_CHANGE_PASSWORD_CLAIM, Boolean.class)));
    }

    public boolean validateJwtToken(String authToken, HttpServletRequest request) {
        try {
            Claims claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(authToken).getPayload();
            Role.valueOf(claims.get("role", String.class));
            UUID.fromString(claims.getSubject());
            if (claims.get("companyId") != null) UUID.fromString(claims.get("companyId", String.class));
            claims.get(MUST_CHANGE_PASSWORD_CLAIM, Boolean.class);
            // Older access JWTs with an eight-hour lifetime predate device sessions.
            if (claims.getExpiration() == null || claims.getIssuedAt() == null
                    || claims.getExpiration().getTime() - claims.getIssuedAt().getTime() > 900_000L) {
                request.setAttribute("jwt_error", "Token đã hết hạn");
                return false;
            }
            String sid = claims.get("sid", String.class);
            if (sid != null) request.setAttribute("sessionId", UUID.fromString(sid));
            Long version = claims.get("sessionVersion", Long.class);
            request.setAttribute("sessionVersion", version == null ? 0L : version);
            return true;
        } catch (ExpiredJwtException e) {
            request.setAttribute("jwt_error", "Token đã hết hạn");
            log.debug("JWT token is expired");
        } catch (SignatureException e) {
            request.setAttribute("jwt_error", "Chữ ký token không hợp lệ");
            log.debug("Invalid JWT signature");
        } catch (MalformedJwtException e) {
            request.setAttribute("jwt_error", "Token không đúng định dạng");
            log.debug("Invalid JWT token");
        } catch (UnsupportedJwtException e) {
            request.setAttribute("jwt_error", "Token không được hỗ trợ");
            log.debug("JWT token is unsupported");
        } catch (IllegalArgumentException | NullPointerException e) {
            request.setAttribute("jwt_error", "Token không hợp lệ");
            log.debug("JWT claims are invalid");
        } catch (JwtException e) {
            request.setAttribute("jwt_error", "Token hết hạn hoặc không hợp lệ");
            log.debug("JWT error");
        }
        return false;
    }
}
