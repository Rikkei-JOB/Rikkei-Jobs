package com.rikkei.jobs.assessment.client;

import com.rikkei.jobs.assessment.config.ExternalUnavailableException;
import com.rikkei.jobs.assessment.dto.response.EvaluationCandidateResponse;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Nguồn dữ liệu của màn "Cần đánh giá": identity, profile và recruitment. Mọi lỗi gọi ngoài trả 503. */
@Slf4j
@Component
public class EvaluationTaskClient {
    private static final int LOOKUP_LIMIT = 100;

    private final RestClient identity;
    private final RestClient profile;
    private final RestClient recruitment;

    public EvaluationTaskClient(
            @Value("${app.identity.base-url}") String identityUrl,
            @Value("${app.profile.base-url}") String profileUrl,
            @Value("${app.recruitment.base-url}") String recruitmentUrl,
            @Value("${app.internal.service-key:}") String serviceKey) {
        var requests = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build());
        requests.setReadTimeout(Duration.ofSeconds(5));
        var builder = RestClient.builder().requestFactory(requests).defaultHeader("X-Internal-Key", serviceKey);
        identity = builder.clone().baseUrl(identityUrl).build();
        profile = builder.clone().baseUrl(profileUrl).build();
        recruitment = builder.clone().baseUrl(recruitmentUrl).build();
    }

    public record User(UUID userId, String email, String fullName) {}
    public record Internship(UUID userId, String batchId, String batchName, String topicName, LocalDate endDate) {}
    public record InterviewRound(UUID roundId, UUID userId, int roundNo, String roundName, String jobTitle,
                                 String companyName, Instant scheduledAt) {}
    public record CandidateSummary(List<EvaluationCandidateResponse.Skill> skills,
                                   EvaluationCandidateResponse.Internship internship) {}

    public Map<UUID, User> users(Collection<UUID> userIds) {
        List<UUID> ids = userIds.stream().distinct().toList();
        Map<UUID, User> found = new HashMap<>();
        for (int from = 0; from < ids.size(); from += LOOKUP_LIMIT) {
            List<UUID> page = ids.subList(from, Math.min(ids.size(), from + LOOKUP_LIMIT));
            List<User> users = call("identity-service", () -> identity.post().uri("/internal/users/lookup")
                    .contentType(MediaType.APPLICATION_JSON).body(Map.of("userIds", page))
                    .retrieve().body(new ParameterizedTypeReference<>() {}));
            users.forEach(user -> found.put(user.userId(), user));
        }
        return found;
    }

    public List<Internship> internships(String mentorEmail, String authorization) {
        return call("profile-service", () -> profile.post().uri("/internal/mentor-internships")
                .header(HttpHeaders.AUTHORIZATION, authorization).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("mentorEmail", mentorEmail))
                .retrieve().body(new ParameterizedTypeReference<>() {}));
    }

    public List<InterviewRound> interviewRounds(String authorization) {
        return call("recruitment-service", () -> recruitment.get().uri("/internal/mentor-rounds")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .retrieve().body(new ParameterizedTypeReference<>() {}));
    }

    public CandidateSummary candidate(UUID userId, String batchId, String authorization) {
        return call("profile-service", () -> profile.get()
                .uri(uri -> {
                    uri.path("/internal/profiles/{userId}/evaluation-summary");
                    if (batchId == null) {
                        return uri.build(userId);
                    }
                    return uri.queryParam("batchId", "{batchId}").build(userId, batchId);
                })
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .retrieve().body(CandidateSummary.class));
    }

    private <T> T call(String service, Supplier<T> request) {
        try {
            T body = request.get();
            if (body != null) {
                return body;
            }
            log.error("{} trả phản hồi rỗng cho màn đánh giá của mentor", service);
        } catch (RestClientException ex) {
            log.error("Không gọi được {} cho màn đánh giá của mentor: {}", service, ex.getMessage());
        }
        throw new ExternalUnavailableException("Hệ thống tạm thời không phản hồi, vui lòng thử lại.");
    }
}
