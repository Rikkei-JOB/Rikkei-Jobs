package com.rikkei.jobs.learning.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.learning.config.AppProperties;
import com.rikkei.jobs.learning.exception.LearningErrorCode;
import com.rikkei.jobs.learning.exception.LearningException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Client HTTP lấy yêu cầu kỹ năng của JD từ company-service.
 * Không thử lại; 404 thành {@link ResourceNotFoundException}, mọi lỗi khác thành {@code EXTERNAL_UNAVAILABLE}.
 */
@Slf4j
@Component
public class HttpJobSkillClient implements JobSkillClient {

    private static final String NOT_FOUND_MESSAGE = "Không tìm thấy JD";
    private static final String UNAVAILABLE_MESSAGE =
            "Không lấy được yêu cầu kỹ năng của JD, vui lòng thử lại.";

    private final RestClient restClient;
    private final String serviceKey;

    @Autowired
    public HttpJobSkillClient(AppProperties properties) {
        this(properties, Duration.ofSeconds(5));
    }

    public HttpJobSkillClient(AppProperties properties, Duration timeout) {
        this.restClient = ClientSupport.restClient(properties.getCompany().getBaseUrl(), timeout);
        this.serviceKey = properties.getInternal().getServiceKey();
    }

    @Override
    public JobRequirements jobRequirements(UUID jobId) {
        if (serviceKey == null || serviceKey.isBlank()) {
            log.error("Thiếu app.internal.service-key, không gọi được company-service");
            throw unavailable();
        }
        if (jobId == null) {
            log.error("Thiếu jobId khi lấy yêu cầu kỹ năng từ company-service");
            throw unavailable();
        }
        try {
            JsonNode body = restClient.get()
                    .uri("/internal/jobs/{jobId}/skills", jobId)
                    .header("X-Internal-Key", serviceKey)
                    .retrieve()
                    .body(JsonNode.class);
            if (body == null || !body.isObject()) {
                log.error("company-service trả yêu cầu kỹ năng JD rỗng hoặc không phải object JSON");
                throw unavailable();
            }
            JsonNode jobIdNode = body.get("jobId");
            UUID resolvedJobId = (jobIdNode == null || jobIdNode.isNull())
                    ? jobId
                    : parseUuid(jobIdNode, "jobId");

            JsonNode titleNode = body.get("title");
            String title;
            if (titleNode == null || titleNode.isNull()) {
                title = "";
            } else if (titleNode.isTextual()) {
                title = titleNode.textValue();
            } else {
                log.error("Trường title từ company-service không phải chuỗi");
                throw unavailable();
            }

            JsonNode skillsNode = body.get("skills");
            if (skillsNode == null || !skillsNode.isArray()) {
                log.error("company-service trả phản hồi thiếu mảng skills");
                throw unavailable();
            }
            List<JobRequirement> skills = new ArrayList<>(skillsNode.size());
            for (JsonNode item : skillsNode) {
                if (item == null || !item.isObject()) {
                    log.error("Phần tử kỹ năng JD từ company-service không phải object JSON");
                    throw unavailable();
                }
                UUID skillId = parseUuid(item.get("skillId"), "skillId");
                JsonNode requiredNode = item.get("required");
                JsonNode minScoreNode = item.get("minScore");
                if (requiredNode == null || !requiredNode.isBoolean()
                        || minScoreNode == null || !minScoreNode.isIntegralNumber()
                        || !minScoreNode.canConvertToInt()) {
                    log.error("Phần tử kỹ năng JD từ company-service thiếu hoặc sai kiểu required/minScore");
                    throw unavailable();
                }
                skills.add(new JobRequirement(skillId, requiredNode.booleanValue(), minScoreNode.intValue()));
            }
            return new JobRequirements(resolvedJobId, title, List.copyOf(skills));
        } catch (ResourceNotFoundException | LearningException e) {
            throw e;
        } catch (HttpClientErrorException.NotFound e) {
            throw new ResourceNotFoundException(NOT_FOUND_MESSAGE);
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == 404) {
                throw new ResourceNotFoundException(NOT_FOUND_MESSAGE);
            }
            log.error("company-service trả mã lỗi HTTP {} khi lấy kỹ năng JD", e.getStatusCode().value());
            throw unavailable();
        } catch (Exception e) {
            log.error("Không lấy được kỹ năng JD từ company-service ({})", e.getClass().getSimpleName());
            throw unavailable();
        }
    }

    private static UUID parseUuid(JsonNode node, String fieldName) {
        if (node == null || !node.isTextual()) {
            log.error("Trường {} từ company-service thiếu hoặc không phải chuỗi", fieldName);
            throw unavailable();
        }
        String text = node.textValue();
        if (text.length() != 36) {
            log.error("Trường {} từ company-service không đúng định dạng UUID", fieldName);
            throw unavailable();
        }
        try {
            return UUID.fromString(text);
        } catch (IllegalArgumentException e) {
            log.error("Trường {} từ company-service không đúng định dạng UUID", fieldName);
            throw unavailable();
        }
    }

    private static LearningException unavailable() {
        return new LearningException(LearningErrorCode.EXTERNAL_UNAVAILABLE, UNAVAILABLE_MESSAGE);
    }
}
