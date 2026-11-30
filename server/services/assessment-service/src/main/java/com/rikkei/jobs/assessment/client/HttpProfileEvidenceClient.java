package com.rikkei.jobs.assessment.client;

import com.rikkei.jobs.assessment.config.ExternalUnavailableException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** Không thử lại; mọi lỗi (kể cả khoá cấu hình rỗng) đều thành ExternalUnavailableException. */
@Slf4j
@Component
public class HttpProfileEvidenceClient implements ProfileEvidenceClient {

    private static final String UNAVAILABLE =
            "Hệ thống hồ sơ kỹ năng tạm thời không phản hồi, vui lòng thử lại.";

    private final RestClient restClient;
    private final String serviceKey;

    public HttpProfileEvidenceClient(
            @Value("${app.profile.base-url}") String baseUrl,
            @Value("${app.internal.service-key:}") String serviceKey) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.restClient = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
        this.serviceKey = serviceKey;
    }

    @Override
    public void pushMentorEvidence(
            UUID userId, String evaluationRef, List<MentorSkillRecord> records, String bearerToken) {
        if (serviceKey == null || serviceKey.isBlank()) {
            log.error("Thiếu app.internal.service-key, không gọi được profile-service");
            throw new ExternalUnavailableException(UNAVAILABLE);
        }
        try {
            restClient.post()
                    .uri("/internal/profiles/{userId}/mentor-skills", userId)
                    .header("X-Internal-Key", serviceKey)
                    .header(HttpHeaders.AUTHORIZATION, bearerToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new MentorEvidenceRequest(evaluationRef, records))
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception e) {
            log.error("Không ghi được bằng chứng kỹ năng sang profile-service ({}): {}", evaluationRef, e.getMessage());
            throw new ExternalUnavailableException(UNAVAILABLE);
        }
    }
}
