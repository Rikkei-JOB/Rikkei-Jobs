package com.rikkei.jobs.assessment.client;

import com.rikkei.jobs.assessment.config.ExternalUnavailableException;
import com.rikkei.jobs.common.config.exception.BadRequestException;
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
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/**
 * Không thử lại. Lỗi 4xx (profile-service từ chối dữ liệu) trả về {@link BadRequestException} (400);
 * lỗi 5xx / timeout / khoá cấu hình rỗng trả về {@link ExternalUnavailableException} (503).
 */
@Slf4j
@Component
public class HttpProfileEvidenceClient implements ProfileEvidenceClient {

    private static final String UNAVAILABLE =
            "Hệ thống hồ sơ kỹ năng tạm thời không phản hồi, vui lòng thử lại.";
    private static final String INVALID_PROFILE =
            "Không ghi được bằng chứng kỹ năng: dữ liệu phiếu không hợp lệ với hồ sơ ứng viên.";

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
        } catch (HttpClientErrorException e) {
            // 4xx: profile-service từ chối dữ liệu (hồ sơ không hợp lệ...) → lỗi phía người gọi, trả 400.
            log.warn("profile-service từ chối ghi bằng chứng kỹ năng ({}): {} {}",
                    evaluationRef, e.getStatusCode(), e.getResponseBodyAsString());
            throw new BadRequestException(INVALID_PROFILE);
        } catch (Exception e) {
            // 5xx / timeout / IO → hệ thống ngoài không phản hồi, trả 503.
            log.error("Không ghi được bằng chứng kỹ năng sang profile-service ({}): {}", evaluationRef, e.getMessage());
            throw new ExternalUnavailableException(UNAVAILABLE);
        }
    }
}
