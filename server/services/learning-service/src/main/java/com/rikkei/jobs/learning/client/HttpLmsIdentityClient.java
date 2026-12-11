package com.rikkei.jobs.learning.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.learning.config.AppProperties;
import com.rikkei.jobs.learning.exception.LearningErrorCode;
import com.rikkei.jobs.learning.exception.LearningException;
import java.time.Duration;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Client HTTP lấy {@code lmsUserId} từ endpoint nội bộ của identity-service.
 * Không thử lại; 404 thành {@link ResourceNotFoundException}, mọi lỗi khác thành {@code EXTERNAL_UNAVAILABLE}.
 */
@Slf4j
@Component
public class HttpLmsIdentityClient implements LmsIdentityClient {

    private static final String NOT_FOUND_MESSAGE = "Tài khoản chưa liên kết với LMS";
    private static final String UNAVAILABLE_MESSAGE =
            "Không lấy được thông tin liên kết LMS của tài khoản, vui lòng thử lại.";
    private static final int MAX_LMS_USER_ID_LENGTH = 100;

    private final RestClient restClient;
    private final String baseUrl;
    private final String serviceKey;

    @Autowired
    public HttpLmsIdentityClient(AppProperties properties) {
        this(properties, Duration.ofSeconds(5));
    }

    public HttpLmsIdentityClient(AppProperties properties, Duration timeout) {
        this.baseUrl = properties.getIdentity().getBaseUrl();
        this.restClient = ClientSupport.restClient(baseUrl, timeout);
        this.serviceKey = properties.getInternal().getServiceKey();
    }

    @Override
    public String lmsUserId(UUID userId) {
        if (serviceKey == null || serviceKey.isBlank()) {
            log.error("Thiếu app.internal.service-key, không gọi được identity-service");
            throw unavailable();
        }
        if (baseUrl == null || baseUrl.isBlank()) {
            log.error("Thiếu app.identity.base-url, không gọi được identity-service");
            throw unavailable();
        }
        if (userId == null) {
            log.error("Thiếu userId khi lấy lmsUserId từ identity-service");
            throw unavailable();
        }
        try {
            JsonNode body = restClient.get()
                    .uri("/internal/users/{id}/lms-identity", userId)
                    .header("X-Internal-Key", serviceKey)
                    .retrieve()
                    .body(JsonNode.class);
            if (body == null || !body.isObject()) {
                log.error("identity-service trả lms-identity rỗng hoặc không phải object JSON");
                throw unavailable();
            }
            JsonNode userIdNode = body.get("userId");
            if (userIdNode == null || !userIdNode.isTextual()) {
                log.error("Trường userId từ identity-service thiếu hoặc không phải chuỗi");
                throw unavailable();
            }
            UUID returned;
            try {
                returned = UUID.fromString(userIdNode.textValue());
            } catch (IllegalArgumentException e) {
                log.error("Trường userId từ identity-service không đúng định dạng UUID");
                throw unavailable();
            }
            if (!returned.equals(userId)) {
                log.error("identity-service trả userId khác với userId yêu cầu");
                throw unavailable();
            }
            JsonNode lmsNode = body.get("lmsUserId");
            if (lmsNode == null || !lmsNode.isTextual()) {
                log.error("Trường lmsUserId từ identity-service thiếu hoặc không phải chuỗi");
                throw unavailable();
            }
            String lmsUserId = lmsNode.textValue();
            if (lmsUserId.isBlank() || lmsUserId.length() > MAX_LMS_USER_ID_LENGTH) {
                log.error("Trường lmsUserId từ identity-service rỗng hoặc quá dài");
                throw unavailable();
            }
            return lmsUserId;
        } catch (ResourceNotFoundException | LearningException e) {
            throw e;
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == 404) {
                throw new ResourceNotFoundException(NOT_FOUND_MESSAGE);
            }
            log.error("identity-service trả mã lỗi HTTP {} khi lấy lms-identity", e.getStatusCode().value());
            throw unavailable();
        } catch (Exception e) {
            log.error("Không lấy được lms-identity từ identity-service ({})", e.getClass().getSimpleName());
            throw unavailable();
        }
    }

    private static LearningException unavailable() {
        return new LearningException(LearningErrorCode.EXTERNAL_UNAVAILABLE, UNAVAILABLE_MESSAGE);
    }
}
