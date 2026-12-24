package com.rikkei.jobs.identity.service;

import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.common.config.security.jwt.EvaluationSessionJwt;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.identity.config.exception.ApiException;
import com.rikkei.jobs.identity.config.exception.ErrorCode;
import com.rikkei.jobs.identity.entity.User;
import com.rikkei.jobs.identity.entity.UserStatus;
import com.rikkei.jobs.identity.repository.UserRepository;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class EvaluationIdentityService {
    private static final Duration SESSION_TTL = Duration.ofHours(1);

    private final UserRepository users;
    private final EvaluationSessionJwt signer;

    public EvaluationIdentityService(UserRepository users,
            @Value("${app.evaluation.session-secret:${EVALUATION_SESSION_SECRET:}}") String sessionSecret) {
        this.users = users;
        signer = sessionSecret.isBlank() ? null : new EvaluationSessionJwt(sessionSecret);
    }

    public UUID candidateId(String lmsUserId) {
        return users.findByLmsUserId(lmsUserId)
                .filter(user -> user.getRole() == Role.CANDIDATE && user.getStatus() == UserStatus.ACTIVE)
                .map(User::getId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tài khoản thực tập sinh"));
    }

    public UUID mentorId(String mentorEmail) {
        String email = mentorEmail.trim().toLowerCase(Locale.ROOT);
        User mentor = users.findByEmail(email).orElseGet(() -> createMentor(email));
        validateMentor(mentor);
        return mentor.getId();
    }

    public String mentorEmail(UUID mentorId) {
        User mentor = users.findById(mentorId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tài khoản mentor"));
        validateMentor(mentor);
        return mentor.getEmail();
    }

    private User createMentor(String email) {
        var mentor = new User();
        mentor.setEmail(email);
        mentor.setFullName(email);
        mentor.setRole(Role.MENTOR);
        try {
            return users.saveAndFlush(mentor);
        } catch (DataIntegrityViolationException ex) {
            return users.findByEmail(email).orElseThrow(() -> ex);
        }
    }

    public record IssuedSession(String accessToken, Instant expiresAt) {}

    public IssuedSession issue(UUID mentorId, UUID evaluationId, UUID linkId, Instant linkExpiresAt) {
        User mentor = users.findById(mentorId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tài khoản mentor"));
        validateMentor(mentor);
        if (signer == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Chưa cấu hình phiên đánh giá");
        }
        Instant now = Instant.now();
        Instant limit = now.plus(SESSION_TTL);
        Instant expiresAt = (linkExpiresAt.isBefore(limit) ? linkExpiresAt : limit).truncatedTo(ChronoUnit.SECONDS);
        if (!expiresAt.isAfter(now)) {
            throw new ResponseStatusException(HttpStatus.GONE, "Liên kết đánh giá đã hết hạn");
        }
        return new IssuedSession(signer.issue(
                new EvaluationSessionJwt.Session(mentorId, evaluationId, linkId, expiresAt), now), expiresAt);
    }

    private void validateMentor(User mentor) {
        if (mentor.getRole() != Role.MENTOR) {
            throw new ApiException(ErrorCode.EMAIL_EXISTS);
        }
        if (mentor.getStatus() != UserStatus.ACTIVE || mentor.isLoginBlocked()
                || mentor.isLockedAt(Instant.now()) || Boolean.TRUE.equals(mentor.getMustChangePassword())) {
            throw new ApiException(ErrorCode.ACCOUNT_DISABLED);
        }
    }
}
