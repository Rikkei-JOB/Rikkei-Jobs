package com.rikkei.jobs.assessment.client;

import com.rikkei.jobs.assessment.config.ExternalUnavailableException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** POST /internal/change-logs của profile-service, kèm khoá nội bộ và token ADMIN của người sửa. Không thử lại. */
@Slf4j
@Component
public class HttpChangeLogClient implements ChangeLogClient {

    private static final String UNAVAILABLE =
            "Không ghi được lịch sử thay đổi nên chưa lưu mẫu phiếu, vui lòng thử lại.";

    private final RestClient restClient;
    private final String serviceKey;

    public HttpChangeLogClient(
            @Value("${app.profile.base-url}") String baseUrl,
            @Value("${app.internal.service-key:}") String serviceKey) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.restClient = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
        this.serviceKey = serviceKey;
    }

    private record Body(String entity, String entityId, String reason, List<Change> changes) { }

    @Override
    public void record(String entityId, String reason, List<Change> changes, String bearerToken) {
        if (changes.isEmpty()) {
            return;
        }
        if (serviceKey == null || serviceKey.isBlank()) {
            log.error("Thiếu app.internal.service-key, không ghi được nhật ký sang profile-service");
            throw new ExternalUnavailableException(UNAVAILABLE);
        }
        try {
            restClient.post()
                    .uri("/internal/change-logs")
                    .header("X-Internal-Key", serviceKey)
                    .header(HttpHeaders.AUTHORIZATION, bearerToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new Body("EVALUATION_TEMPLATE", entityId, reason == null || reason.isBlank() ? null : reason.strip(), changes))
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception e) {
            log.error("Không ghi được nhật ký mẫu phiếu {} sang profile-service: {}", entityId, e.getMessage());
            throw new ExternalUnavailableException(UNAVAILABLE);
        }
    }
}
