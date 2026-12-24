package com.rikkei.jobs.learning.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.rikkei.jobs.learning.config.AppProperties;
import com.rikkei.jobs.learning.exception.LearningErrorCode;
import com.rikkei.jobs.learning.exception.LearningException;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/** Không thử lại; mọi lỗi (kể cả khoá nội bộ hay token rỗng) đều thành EXTERNAL_UNAVAILABLE. */
@Slf4j
@Component
public class HttpProfileSkillClient implements ProfileSkillClient {

    private static final String UNAVAILABLE_MESSAGE =
            "Không lấy được điểm kỹ năng của ứng viên, vui lòng thử lại.";

    private final RestClient restClient;
    private final String serviceKey;

    @Autowired
    public HttpProfileSkillClient(AppProperties properties) {
        this(properties, Duration.ofSeconds(5));
    }

    public HttpProfileSkillClient(AppProperties properties, Duration timeout) {
        this.restClient = ClientSupport.restClient(properties.getProfile().getBaseUrl(), timeout);
        this.serviceKey = properties.getInternal().getServiceKey();
    }

    @Override
    public Map<UUID, BigDecimal> verifiedScores(UUID userId, String authorization) {
        if (serviceKey == null || serviceKey.isBlank()) {
            log.error("Thiếu app.internal.service-key, không gọi được profile-service");
            throw unavailable();
        }
        if (authorization == null || authorization.isBlank()) {
            log.error("Thiếu header Authorization, không gọi được profile-service");
            throw unavailable();
        }
        if (userId == null) {
            log.error("Thiếu userId khi lấy điểm kỹ năng từ profile-service");
            throw unavailable();
        }
        try {
            JsonNode body = restClient.get()
                    .uri("/internal/profiles/{userId}/verified-skills", userId)
                    .header("X-Internal-Key", serviceKey)
                    .header(HttpHeaders.AUTHORIZATION, authorization)
                    .retrieve()
                    .body(JsonNode.class);
            if (body == null || !body.isArray()) {
                log.error("profile-service trả điểm kỹ năng rỗng hoặc không phải mảng JSON");
                throw unavailable();
            }
            Map<UUID, BigDecimal> scores = new HashMap<>();
            for (JsonNode item : body) {
                if (item == null || !item.isObject()) {
                    log.error("Phần tử điểm kỹ năng từ profile-service không phải object JSON");
                    throw unavailable();
                }
                JsonNode skillIdNode = item.get("skillId");
                JsonNode scoreNode = item.get("verifiedScore");
                if (skillIdNode == null || !skillIdNode.isTextual()
                        || scoreNode == null || !scoreNode.isNumber()) {
                    log.error("Phần tử điểm kỹ năng từ profile-service thiếu hoặc sai kiểu skillId/verifiedScore");
                    throw unavailable();
                }
                String skillIdText = skillIdNode.textValue();
                if (skillIdText.length() != 36) {
                    log.error("skillId từ profile-service không đúng định dạng UUID");
                    throw unavailable();
                }
                UUID skillId;
                try {
                    skillId = UUID.fromString(skillIdText);
                } catch (IllegalArgumentException e) {
                    log.error("skillId từ profile-service không đúng định dạng UUID");
                    throw unavailable();
                }
                scores.put(skillId, scoreNode.decimalValue());
            }
            return scores;
        } catch (LearningException e) {
            throw e;
        } catch (RestClientResponseException e) {
            log.error("profile-service trả mã lỗi HTTP {} khi lấy điểm kỹ năng", e.getStatusCode().value());
            throw unavailable();
        } catch (Exception e) {
            log.error("Không lấy được điểm kỹ năng từ profile-service ({})", e.getClass().getSimpleName());
            throw unavailable();
        }
    }

    private static LearningException unavailable() {
        return new LearningException(LearningErrorCode.EXTERNAL_UNAVAILABLE, UNAVAILABLE_MESSAGE);
    }
}
