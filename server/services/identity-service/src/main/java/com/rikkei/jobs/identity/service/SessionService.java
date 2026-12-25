package com.rikkei.jobs.identity.service;

import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.identity.entity.User;
import com.rikkei.jobs.identity.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Objects;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class SessionService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Duration LIFETIME = Duration.ofDays(7);
    private final JdbcTemplate db;
    private final JwtUtils jwt;
    private final UserRepository users;
    private final Clock clock;

    public record Grant(String reference, String access, String refresh, Duration remaining) {
        public boolean web() { return reference.startsWith("web-"); }
        @Override public String toString() { return "Grant[redacted]"; }
    }

    private record Session(UUID user, long version, String role, UUID company, boolean web,
                           Instant expires, String hash, Instant window, int count) {}

    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private Grant issue(User user, UUID id, boolean web, Duration remaining) {
        byte[] secret = new byte[32];
        RANDOM.nextBytes(secret);
        String ref = (web ? "web-" : "api-") + id;
        String access = jwt.generateJwtToken(user.getId(), user.getRole(), user.getCompanyId(),
                Boolean.TRUE.equals(user.getMustChangePassword()), user.getSessionVersion(), id);
        return new Grant(ref, access, ref + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(secret),
                remaining);
    }

    @Transactional
    public Grant open(User user, boolean web) {
        UUID id = UUID.randomUUID();
        Instant now = clock.instant();
        Grant grant = issue(user, id, web, LIFETIME);
        db.update("delete from login_sessions where expires_at <= ?", Timestamp.from(now));
        db.update("""
                insert into login_sessions
                (id,user_id,session_version,role,company_id,web,expires_at,refresh_hash,window_start)
                values (?,?,?,?,?,?,?,?,?)
                """, id, user.getId(), user.getSessionVersion(), user.getRole().name(), user.getCompanyId(),
                web, Timestamp.from(now.plus(LIFETIME)), hash(grant.refresh()), Timestamp.from(now));
        return grant;
    }

    public boolean active(UUID id, UUID user) {
        return Boolean.TRUE.equals(db.queryForObject("""
                select exists(select 1 from login_sessions where id=? and user_id=? and expires_at>?)
                """, Boolean.class, id, user, Timestamp.from(clock.instant())));
    }

    private Session lock(UUID id) {
        return db.query("select * from login_sessions where id=? for update", (rs, n) ->
                new Session(rs.getObject("user_id", UUID.class), rs.getLong("session_version"),
                        rs.getString("role"), rs.getObject("company_id", UUID.class), rs.getBoolean("web"),
                        rs.getTimestamp("expires_at").toInstant(), rs.getString("refresh_hash"),
                        rs.getTimestamp("window_start").toInstant(), rs.getInt("refresh_count")), id)
                .stream().findFirst().orElse(null);
    }

    public static class TooFrequent extends RuntimeException {}

    /** Commit revocation before the controller returns 401. Only a known, spent secret signals replay. */
    @Transactional
    public Grant rotate(UUID id, String credential) {
        Session s = lock(id);
        if (s == null) return null;
        String digest = hash(credential);
        if (!s.hash.equals(digest)) {
            db.update("""
                    delete from login_sessions where id=? and exists
                    (select 1 from spent_refresh_tokens where session_id=? and token_hash=?)
                    """, id, id, digest);
            return null;
        }
        Instant now = clock.instant();
        User user = users.findById(s.user).orElse(null);
        if (!s.expires.isAfter(now) || user == null || user.isLoginBlocked() || user.isLockedAt(now)
                || user.getSessionVersion() != s.version || !user.getRole().name().equals(s.role)
                || !Objects.equals(user.getCompanyId(), s.company)) {
            db.update("delete from login_sessions where id=?", id);
            return null;
        }
        boolean reset = !now.isBefore(s.window.plusSeconds(60));
        if (!reset && s.count >= 10) throw new TooFrequent();
        Grant next = issue(user, id, s.web, Duration.between(now, s.expires));
        db.update("insert into spent_refresh_tokens(session_id,token_hash) values (?,?)", id, digest);
        db.update("update login_sessions set refresh_hash=?,window_start=?,refresh_count=? where id=?",
                hash(next.refresh()), Timestamp.from(reset ? now : s.window), reset ? 1 : s.count + 1, id);
        return next;
    }

    @Transactional
    public void logout(UUID id, String credential) {
        Session session = lock(id);
        if (session == null) return;
        String digest = hash(credential);
        db.update("""
                delete from login_sessions where id=? and (refresh_hash=? or exists
                (select 1 from spent_refresh_tokens where session_id=? and token_hash=?))
                """, id, digest, id, digest);
    }

    public void logoutAccess(UUID id, UUID user) {
        db.update("delete from login_sessions where id=? and user_id=?", id, user);
    }
}
