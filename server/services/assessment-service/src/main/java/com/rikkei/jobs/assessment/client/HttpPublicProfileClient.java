package com.rikkei.jobs.assessment.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.rikkei.jobs.assessment.config.ExternalUnavailableException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** Không thử lại; mọi lỗi (kể cả khoá cấu hình rỗng) đều thành ExternalUnavailableException. */
@Slf4j
@Component
public class HttpPublicProfileClient implements PublicProfileClient {

    private static final String UNAVAILABLE =
            "Hệ thống hồ sơ kỹ năng tạm thời không phản hồi, vui lòng thử lại.";

    private final RestClient restClient;
    private final String serviceKey;

    public HttpPublicProfileClient(
            @Value("${app.profile.base-url}") String baseUrl,
            @Value("${app.internal.service-key:}") String serviceKey) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(5));
        this.restClient = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
        this.serviceKey = serviceKey;
    }

    @Override
    public boolean isPublic(UUID userId, String bearerToken) {
        if (serviceKey == null || serviceKey.isBlank()) {
            log.error("Thiếu app.internal.service-key, không gọi được profile-service");
            throw new ExternalUnavailableException(UNAVAILABLE);
        }
        try {
            JsonNode body = restClient.get()
                    .uri(uri -> uri.path("/internal/profiles/public-candidates")
                            .queryParam("userIds", userId)
                            .build())
                    .header("X-Internal-Key", serviceKey)
                    .header(HttpHeaders.AUTHORIZATION, bearerToken)
                    .retrieve()
                    .body(JsonNode.class);
            if (body == null || !body.path("items").isArray()) {
                log.error("profile-service trả danh sách ứng viên công khai sai định dạng");
                throw new ExternalUnavailableException(UNAVAILABLE);
            }
            for (JsonNode item : body.get("items")) {
                if (userId.toString().equalsIgnoreCase(item.path("userId").asText())) {
                    return true;
                }
            }
            return false;
        } catch (ExternalUnavailableException e) {
            throw e;
        } catch (Exception e) {
            log.error("Không kiểm tra được hồ sơ công khai của {}: {}", userId, e.getMessage());
            throw new ExternalUnavailableException(UNAVAILABLE);
        }
    }
}
