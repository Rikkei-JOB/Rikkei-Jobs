package com.rikkei.jobs.learning.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.rikkei.jobs.learning.config.AppProperties;
import com.rikkei.jobs.learning.exception.LearningErrorCode;
import com.rikkei.jobs.learning.exception.LearningException;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Client HTTP lấy lớp, khoá của ứng viên từ profile-service bằng {@code X-Internal-Key}, không gửi JWT.
 * Không thử lại; 404 thành rỗng, mọi lỗi khác thành {@code EXTERNAL_UNAVAILABLE}.
 */
@Slf4j
@Component
public class HttpProfileCohortClient implements ProfileCohortClient {

    private static final String UNAVAILABLE_MESSAGE =
            "Không lấy được thông tin lớp, khoá từ hồ sơ, vui lòng thử lại.";

    private final RestClient restClient;
    private final String baseUrl;
    private final String serviceKey;

    @Autowired
    public HttpProfileCohortClient(AppProperties properties) {
        this(properties, Duration.ofSeconds(5));
    }

    public HttpProfileCohortClient(AppProperties properties, Duration timeout) {
        this.baseUrl = properties.getProfile().getBaseUrl();
        this.restClient = ClientSupport.restClient(baseUrl, timeout);
        this.serviceKey = properties.getInternal().getServiceKey();
    }

    @Override
    public Optional<CohortInfo> find(UUID userId) {
        if (serviceKey == null || serviceKey.isBlank()) {
            log.error("Thiếu app.internal.service-key, không gọi được profile-service");
            throw unavailable();
        }
        if (baseUrl == null || baseUrl.isBlank()) {
            log.error("Thiếu app.profile.base-url, không gọi được profile-service");
            throw unavailable();
        }
        if (userId == null) {
            log.error("Thiếu userId khi lấy lớp, khoá của ứng viên");
            throw unavailable();
        }
        try {
            JsonNode body = restClient.get()
                    .uri("/internal/profiles/{userId}/cohort", userId)
                    .header("X-Internal-Key", serviceKey)
                    .exchange((request, response) -> {
                        int status = response.getStatusCode().value();
                        if (status == 404) {
                            return null;
                        }
                        if (response.getStatusCode().isError()) {
                            log.error("profile-service trả mã lỗi {} khi lấy lớp, khoá", status);
                            throw unavailable();
                        }
                        JsonNode node = response.bodyTo(JsonNode.class);
                        if (node == null || !node.isObject()) {
                            log.error("profile-service trả lớp, khoá rỗng hoặc không phải object JSON");
                            throw unavailable();
                        }
                        return node;
                    });
            if (body == null) {
                return Optional.empty();
            }
            return Optional.of(new CohortInfo(text(body, "fullName"), text(body, "classCode"), text(body, "courseName")));
        } catch (LearningException e) {
            throw e;
        } catch (Exception e) {
            log.error("Không lấy được lớp, khoá từ profile-service ({})", e.getClass().getSimpleName());
            throw unavailable();
        }
    }

    private static String text(JsonNode body, String field) {
        JsonNode node = body.get(field);
        if (node == null || !node.isTextual()) {
            log.error("Trường {} từ profile-service thiếu hoặc không phải chuỗi", field);
            throw unavailable();
        }
        return node.textValue();
    }

    private static LearningException unavailable() {
        return new LearningException(LearningErrorCode.EXTERNAL_UNAVAILABLE, UNAVAILABLE_MESSAGE);
    }
}
