package com.rikkei.jobs.learning.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.rikkei.jobs.learning.config.AppProperties;
import com.rikkei.jobs.learning.exception.LearningErrorCode;
import com.rikkei.jobs.learning.exception.LearningException;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/** Không thử lại; mọi lỗi mạng, timeout, status không 2xx hoặc dữ liệu sai định dạng đều thành EXTERNAL_UNAVAILABLE. */
@Slf4j
@Component
public class HttpSkillCatalogClient implements SkillCatalogClient {

    private static final String UNAVAILABLE_MESSAGE =
            "Không lấy được danh mục kỹ năng, vui lòng thử lại.";

    private final RestClient restClient;

    @Autowired
    public HttpSkillCatalogClient(AppProperties properties) {
        this(properties, Duration.ofSeconds(5));
    }

    public HttpSkillCatalogClient(AppProperties properties, Duration timeout) {
        this.restClient = ClientSupport.restClient(properties.getProfile().getBaseUrl(), timeout);
    }

    @Override
    public Map<UUID, CatalogSkill> catalog() {
        try {
            JsonNode body = restClient.get()
                    .uri("/skills")
                    .retrieve()
                    .body(JsonNode.class);
            if (body == null || !body.isArray()) {
                log.error("profile-service trả danh mục kỹ năng rỗng hoặc không phải mảng JSON");
                throw unavailable();
            }
            Map<UUID, CatalogSkill> skills = new LinkedHashMap<>();
            for (JsonNode item : body) {
                if (item == null || !item.isObject()) {
                    log.error("Phần tử danh mục kỹ năng từ profile-service không phải object JSON");
                    throw unavailable();
                }
                UUID id = parseUuid(item.get("id"));
                String code = item.path("code").asText("");
                String rawName = item.path("name").asText("");
                String name = rawName.isBlank() ? code : rawName;
                skills.put(id, new CatalogSkill(id, code, name));
            }
            return skills;
        } catch (LearningException e) {
            throw e;
        } catch (RestClientResponseException e) {
            log.error("profile-service trả mã lỗi HTTP {} khi lấy danh mục kỹ năng", e.getStatusCode().value());
            throw unavailable();
        } catch (Exception e) {
            log.error("Không lấy được danh mục kỹ năng từ profile-service ({})", e.getClass().getSimpleName());
            throw unavailable();
        }
    }

    private static UUID parseUuid(JsonNode idNode) {
        if (idNode == null || !idNode.isTextual()) {
            log.error("Phần tử danh mục kỹ năng từ profile-service thiếu hoặc sai kiểu id");
            throw unavailable();
        }
        String idText = idNode.textValue();
        if (idText.length() != 36) {
            log.error("id kỹ năng từ profile-service không đúng định dạng UUID");
            throw unavailable();
        }
        try {
            return UUID.fromString(idText);
        } catch (IllegalArgumentException e) {
            log.error("id kỹ năng từ profile-service không đúng định dạng UUID");
            throw unavailable();
        }
    }

    private static LearningException unavailable() {
        return new LearningException(LearningErrorCode.EXTERNAL_UNAVAILABLE, UNAVAILABLE_MESSAGE);
    }
}
