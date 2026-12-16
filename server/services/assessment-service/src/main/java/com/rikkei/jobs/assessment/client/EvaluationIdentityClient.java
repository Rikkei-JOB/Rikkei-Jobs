package com.rikkei.jobs.assessment.client;

import com.rikkei.jobs.assessment.config.EvaluationLinkException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
public class EvaluationIdentityClient {
    private static final String PREFIX = "/internal/evaluation-identities/";
    private final RestClient identity;
    private final String evaluationKey;
    private final String internalKey;

    public EvaluationIdentityClient(@Value("${app.identity.base-url}") String url,
            @Value("${app.evaluation.internal-key:${INTERNAL_SERVICE_KEY:}}") String evaluationKey,
            @Value("${app.internal.service-key:}") String internalKey) {
        this.evaluationKey = evaluationKey;
        this.internalKey = internalKey;
        var requests = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build());
        requests.setReadTimeout(Duration.ofSeconds(5));
        identity = RestClient.builder().baseUrl(url).requestFactory(requests).build();
    }

    private record Candidate(UUID userId) {}
    private record Mentor(UUID mentorId) {}
    private record CandidateProfile(String fullName) {}
    private record LmsIdentity(UUID userId, String lmsUserId) {}
    private record MentorEmail(String email) {}
    public record Session(String accessToken, Instant expiresAt) {}

    public UUID candidateId(String lmsUserId) {
        Candidate response = exchange("candidate", Map.of("lmsUserId", lmsUserId), Candidate.class);
        if (response.userId() == null) {
            throw EvaluationLinkException.unavailable();
        }
        return response.userId();
    }

    public String candidateName(UUID userId) {
        CandidateProfile profile = lookup("/internal/users/{id}", userId, internalKey, CandidateProfile.class);
        if (profile.fullName() == null || profile.fullName().isBlank()) {
            throw EvaluationLinkException.unavailable();
        }
        return profile.fullName();
    }

    public String candidateLmsId(UUID userId) {
        var candidate = lookup("/internal/users/{id}/lms-identity", userId, internalKey, LmsIdentity.class);
        if (!userId.equals(candidate.userId()) || candidate.lmsUserId() == null || candidate.lmsUserId().isBlank()) {
            throw EvaluationLinkException.unavailable();
        }
        return candidate.lmsUserId();
    }

    public String mentorEmail(UUID mentorId) {
        var mentor = lookup(PREFIX + "mentor/{id}", mentorId, evaluationKey, MentorEmail.class);
        if (mentor.email() == null || mentor.email().isBlank()) {
            throw EvaluationLinkException.unavailable();
        }
        return mentor.email();
    }

    public UUID mentorId(String email) {
        Mentor response = exchange("mentor", Map.of("mentorEmail", email), Mentor.class);
        if (response.mentorId() == null) {
            throw EvaluationLinkException.unavailable();
        }
        return response.mentorId();
    }

    public Session session(UUID mentorId, UUID evaluationId, UUID linkId, Instant linkExpiresAt) {
        Session session = exchange("session", Map.of("mentorId", mentorId, "evaluationId", evaluationId,
                "linkId", linkId, "linkExpiresAt", linkExpiresAt), Session.class);
        if (session.accessToken() == null || session.accessToken().isBlank() || session.expiresAt() == null) {
            throw EvaluationLinkException.unavailable();
        }
        return session;
    }

    private <T> T exchange(String route, Object body, Class<T> type) {
        if (evaluationKey.isBlank()) {
            throw EvaluationLinkException.unavailable();
        }
        try {
            T response = identity.post().uri(PREFIX + route).header("X-Internal-Key", evaluationKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body).retrieve().body(type);
            if (response == null) {
                throw EvaluationLinkException.unavailable();
            }
            return response;
        } catch (RestClientResponseException ex) {
            throw identityError(ex);
        } catch (RestClientException ex) {
            throw EvaluationLinkException.unavailable();
        }
    }

    private <T> T lookup(String path, UUID id, String key, Class<T> type) {
        if (key.isBlank()) {
            throw EvaluationLinkException.unavailable();
        }
        try {
            T response = identity.get().uri(path, id).header("X-Internal-Key", key).retrieve().body(type);
            if (response == null) {
                throw EvaluationLinkException.unavailable();
            }
            return response;
        } catch (RestClientResponseException ex) {
            throw identityError(ex);
        } catch (RestClientException ex) {
            throw EvaluationLinkException.unavailable();
        }
    }

    private static EvaluationLinkException identityError(RestClientResponseException ex) {
        return switch (ex.getStatusCode().value()) {
            case 404 -> new EvaluationLinkException(HttpStatus.NOT_FOUND, "EVALUATION_IDENTITY_NOT_FOUND",
                    "Không tìm thấy tài khoản dùng cho đánh giá");
            case 403, 409 -> new EvaluationLinkException(HttpStatus.FORBIDDEN, "EVALUATION_MENTOR_UNAVAILABLE",
                    "Tài khoản mentor không thể mở liên kết đánh giá");
            case 410 -> new EvaluationLinkException(HttpStatus.GONE, "EVALUATION_LINK_EXPIRED",
                    "Liên kết đánh giá đã hết hạn");
            default -> EvaluationLinkException.unavailable();
        };
    }
}
