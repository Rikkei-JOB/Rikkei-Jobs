package com.rikkei.jobs.learning.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.rikkei.jobs.learning.config.AppProperties;
import com.rikkei.jobs.learning.exception.LearningErrorCode;
import com.rikkei.jobs.learning.exception.LearningException;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Client HTTP ghi bằng chứng khoá học sang profile-service bằng {@code X-Internal-Key}, không gửi JWT.
 * Không thử lại; mọi lỗi đều thành {@code EXTERNAL_UNAVAILABLE}.
 */
@Slf4j
@Component
public class HttpProfileEvidenceClient implements ProfileEvidenceClient {

    private static final String UNAVAILABLE_MESSAGE =
            "Không ghi được bằng chứng khoá học sang hồ sơ, vui lòng thử lại.";
    private static final String SOURCE_REF_PREFIX = "DT02:";

    private final RestClient restClient;
    private final AppProperties properties;
    private final String baseUrl;
    private final String serviceKey;

    @Autowired
    public HttpProfileEvidenceClient(AppProperties properties) {
        this(properties, Duration.ofSeconds(5));
    }

    public HttpProfileEvidenceClient(AppProperties properties, Duration timeout) {
        this.properties = properties;
        this.baseUrl = properties.getProfile().getBaseUrl();
        this.restClient = ClientSupport.restClient(baseUrl, timeout);
        this.serviceKey = properties.getInternal().getServiceKey();
    }

    @Override
    public CourseEvidenceResult write(UUID userId, CourseEvidence evidence) {
        if (serviceKey == null || serviceKey.isBlank()) {
            log.error("Thiếu app.internal.service-key, không gọi được profile-service");
            throw unavailable();
        }
        if (baseUrl == null || baseUrl.isBlank()) {
            log.error("Thiếu app.profile.base-url, không gọi được profile-service");
            throw unavailable();
        }
        BigDecimal weight = properties.getLearning().getCourseEvidenceWeight();
        validate(userId, evidence, weight);

        Map<String, Object> request = new LinkedHashMap<>();
        request.put("sourceRef", evidence.sourceRef());
        request.put("skillId", evidence.skillId().toString());
        request.put("title", evidence.title());
        request.put("score", evidence.score());
        request.put("weight", weight);
        request.put("recordedAt", evidence.recordedAt().toString());

        try {
            JsonNode body = restClient.post()
                    .uri("/internal/profiles/{userId}/lms-course-evidence", userId)
                    .header("X-Internal-Key", serviceKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(JsonNode.class);
            if (body == null || !body.isObject()) {
                log.error("profile-service trả kết quả ghi bằng chứng rỗng hoặc không phải object JSON");
                throw unavailable();
            }
            JsonNode refNode = body.get("sourceRef");
            if (refNode == null || !refNode.isTextual() || !evidence.sourceRef().equals(refNode.textValue())) {
                log.error("profile-service trả sourceRef thiếu hoặc khác với giá trị đã gửi");
                throw unavailable();
            }
            JsonNode scoreNode = body.get("verifiedScore");
            BigDecimal verified = null;
            if (scoreNode != null && !scoreNode.isNull()) {
                if (!scoreNode.isNumber()) {
                    log.error("Trường verifiedScore từ profile-service không phải số");
                    throw unavailable();
                }
                verified = scoreNode.decimalValue();
            }
            return new CourseEvidenceResult(evidence.sourceRef(), verified);
        } catch (LearningException e) {
            throw e;
        } catch (Exception e) {
            log.error("Không ghi được bằng chứng khoá học sang profile-service ({})", e.getClass().getSimpleName());
            throw unavailable();
        }
    }

    private static void validate(UUID userId, CourseEvidence e, BigDecimal weight) {
        String problem = null;
        if (userId == null || e == null) {
            problem = "thiếu userId hoặc evidence";
        } else if (e.sourceRef() == null || !e.sourceRef().startsWith(SOURCE_REF_PREFIX)) {
            problem = "sourceRef không bắt đầu bằng DT02:";
        } else if (e.skillId() == null || e.recordedAt() == null) {
            problem = "thiếu skillId hoặc recordedAt";
        } else if (e.title() == null || e.title().isBlank()) {
            problem = "title rỗng";
        } else if (e.score() == null || e.score().signum() < 0 || e.score().compareTo(new BigDecimal("100")) > 0) {
            problem = "score ngoài khoảng 0..100";
        } else if (weight == null || weight.signum() <= 0) {
            problem = "trọng số bằng chứng phải lớn hơn 0";
        }
        if (problem != null) {
            log.error("Bằng chứng khoá học không hợp lệ: {}", problem);
            throw unavailable();
        }
    }

    private static LearningException unavailable() {
        return new LearningException(LearningErrorCode.EXTERNAL_UNAVAILABLE, UNAVAILABLE_MESSAGE);
    }
}
