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

    public EvaluationIdentityClient(@Value("${app.identity.base-url}") String url,
            @Value("${app.evaluation.internal-key:${INTERNAL_SERVICE_KEY:}}") String evaluationKey) {
        this.evaluationKey = evaluationKey;
        var requests = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build());
        requests.setReadTimeout(Duration.ofSeconds(5));
        identity = RestClient.builder().baseUrl(url).requestFactory(requests)
                .defaultHeader("X-Internal-Key", evaluationKey).build();
    }

    private record Candidate(UUID userId) {}
    private record Mentor(UUID mentorId) {}
    private record CandidateProfile(String fullName) {}
    public record Session(String accessToken, Instant expiresAt) {}

    public UUID candidateId(String lmsUserId) {
        Candidate response = exchange("candidate", Map.of("lmsUserId", lmsUserId), Candidate.class);
        if (response.userId() == null) {
            throw EvaluationLinkException.unavailable();
        }
        return response.userId();
    }

    public String candidateName(UUID userId) {
        try {
            CandidateProfile profile = identity.get().uri("/internal/users/{id}", userId)
                    .retrieve().body(CandidateProfile.class);
            if (profile == null || profile.fullName() == null || profile.fullName().isBlank()) {
                throw EvaluationLinkException.unavailable();
            }
            return profile.fullName();
        } catch (RestClientException ex) {
            throw EvaluationLinkException.unavailable();
        }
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
            T response = identity.post().uri(PREFIX + route).contentType(MediaType.APPLICATION_JSON)
                    .body(body).retrieve().body(type);
            if (response == null) {
                throw EvaluationLinkException.unavailable();
            }
            return response;
        } catch (RestClientResponseException ex) {
            throw switch (ex.getStatusCode().value()) {
                case 404 -> new EvaluationLinkException(HttpStatus.NOT_FOUND, "EVALUATION_IDENTITY_NOT_FOUND",
                        "Không tìm thấy tài khoản dùng cho đánh giá");
                case 403, 409 -> new EvaluationLinkException(HttpStatus.FORBIDDEN, "EVALUATION_MENTOR_UNAVAILABLE",
                        "Tài khoản mentor không thể mở liên kết đánh giá");
                case 410 -> new EvaluationLinkException(HttpStatus.GONE, "EVALUATION_LINK_EXPIRED",
                        "Liên kết đánh giá đã hết hạn");
                default -> EvaluationLinkException.unavailable();
            };
        } catch (RestClientException ex) {
            throw EvaluationLinkException.unavailable();
        }
    }
}
