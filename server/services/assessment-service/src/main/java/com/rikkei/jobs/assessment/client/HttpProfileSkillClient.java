package com.rikkei.jobs.assessment.client;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.cfg.JsonNodeFeature;
import com.rikkei.jobs.assessment.config.ExternalUnavailableException;
import com.rikkei.jobs.common.config.exception.BadRequestException;
import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/**
 * Triển khai HTTP của {@link ProfileSkillClient} dùng {@link RestClient}. Không thử lại; không bao
 * giờ ghi khoá nội bộ hay bearer token vào nhật ký.
 */
@Slf4j
@Component
public class HttpProfileSkillClient implements ProfileSkillClient {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(10);

    private static final String UNAVAILABLE =
            "Hệ thống hồ sơ kỹ năng tạm thời không phản hồi, vui lòng thử lại.";
    private static final String INVALID_SELF_SCORES =
            "Không ghi được điểm tự đánh giá: dữ liệu không hợp lệ với hồ sơ ứng viên.";

    private final RestClient restClient;
    private final String serviceKey;

    @Autowired
    public HttpProfileSkillClient(
            @Value("${app.profile.base-url}") String baseUrl,
            @Value("${app.internal.service-key:}") String serviceKey) {
        this(baseUrl, serviceKey, CONNECT_TIMEOUT, READ_TIMEOUT);
    }

    HttpProfileSkillClient(
            String baseUrl, String serviceKey, Duration connectTimeout, Duration readTimeout) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(connectTimeout).build());
        factory.setReadTimeout(readTimeout);
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .messageConverters(converters -> {
                    for (var converter : converters) {
                        if (converter instanceof MappingJackson2HttpMessageConverter jackson) {
                            jackson.setObjectMapper(jackson.getObjectMapper()
                                    .copy()
                                    .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
                                    .configure(
                                            JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES,
                                            false));
                        }
                    }
                })
                .build();
        this.serviceKey = serviceKey;
    }

    @Override
    public List<SkillRef> listSkills() {
        JsonNode body;
        try {
            body = restClient.get()
                    .uri("/skills")
                    .retrieve()
                    .body(JsonNode.class);
        } catch (Exception e) {
            log.error("Không đọc được danh mục kỹ năng từ profile-service: {}",
                    safeMessage(e, null, serviceKey));
            throw new ExternalUnavailableException(UNAVAILABLE);
        }

        if (body == null || !body.isArray()) {
            log.error("profile-service trả danh mục kỹ năng không đúng định dạng mảng JSON");
            throw new ExternalUnavailableException(UNAVAILABLE);
        }

        List<SkillRef> skills = new ArrayList<>(body.size());
        for (JsonNode item : body) {
            if (item == null || !item.isObject()) {
                log.error("Phần tử danh mục kỹ năng từ profile-service không phải đối tượng JSON");
                throw new ExternalUnavailableException(UNAVAILABLE);
            }
            JsonNode idNode = item.get("id");
            JsonNode codeNode = item.get("code");
            JsonNode nameNode = item.get("name");
            JsonNode activeNode = item.get("active");
            if (idNode == null || !idNode.isTextual()
                    || codeNode == null || !codeNode.isTextual()
                    || nameNode == null || !nameNode.isTextual()
                    || activeNode == null || !activeNode.isBoolean()) {
                log.error("Phần tử danh mục kỹ năng từ profile-service thiếu trường bắt buộc hoặc sai kiểu dữ liệu");
                throw new ExternalUnavailableException(UNAVAILABLE);
            }
            final UUID id;
            try {
                id = UUID.fromString(idNode.asText());
            } catch (IllegalArgumentException e) {
                log.error("Phần tử danh mục kỹ năng từ profile-service có id không hợp lệ");
                throw new ExternalUnavailableException(UNAVAILABLE);
            }
            skills.add(new SkillRef(id, codeNode.asText(), nameNode.asText(), activeNode.asBoolean()));
        }
        return List.copyOf(skills);
    }

    @Override
    public void mergeSelfScores(UUID userId, List<SelfScoreItem> items, String bearerToken) {
        if (serviceKey == null || serviceKey.isBlank()) {
            log.error("Thiếu app.internal.service-key, không gọi được profile-service");
            throw new ExternalUnavailableException(UNAVAILABLE);
        }

        try {
            restClient.post()
                    .uri("/internal/profiles/{userId}/self-scores", userId)
                    .headers(headers -> {
                        headers.set("X-Internal-Key", serviceKey);
                        if (bearerToken != null) {
                            headers.set(HttpHeaders.AUTHORIZATION, bearerToken);
                        }
                    })
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(items)
                    .retrieve()
                    .toBodilessEntity();
        } catch (HttpClientErrorException e) {
            int status = e.getStatusCode().value();
            if (status == 401 || status == 403) {
                log.error("profile-service từ chối xác thực khi ghi điểm tự đánh giá (userId={}, status={})",
                        userId, status);
                throw new ExternalUnavailableException(UNAVAILABLE);
            }
            log.warn("profile-service từ chối dữ liệu điểm tự đánh giá (userId={}, status={})",
                    userId, status);
            throw new BadRequestException(INVALID_SELF_SCORES);
        } catch (Exception e) {
            log.error("Không ghi được điểm tự đánh giá sang profile-service (userId={}): {}",
                    userId, safeMessage(e, bearerToken, serviceKey));
            throw new ExternalUnavailableException(UNAVAILABLE);
        }
    }

    @Override
    public List<OwnSkill> readOwnSkills(String bearerToken) {
        JsonNode body;
        try {
            body = restClient.get()
                    .uri("/profiles/me/skills")
                    .headers(headers -> {
                        if (bearerToken != null) {
                            headers.set(HttpHeaders.AUTHORIZATION, bearerToken);
                        }
                    })
                    .retrieve()
                    .body(JsonNode.class);
        } catch (Exception e) {
            log.error("Không đọc được điểm kỹ năng của ứng viên từ profile-service: {}",
                    safeMessage(e, bearerToken, serviceKey));
            throw new ExternalUnavailableException(UNAVAILABLE);
        }

        if (body == null || !body.isArray()) {
            log.error("profile-service trả danh sách kỹ năng của ứng viên không đúng định dạng mảng JSON");
            throw new ExternalUnavailableException(UNAVAILABLE);
        }

        List<OwnSkill> skills = new ArrayList<>(body.size());
        for (JsonNode item : body) {
            if (item == null || !item.isObject()) {
                log.error("Phần tử kỹ năng ứng viên từ profile-service không phải đối tượng JSON");
                throw new ExternalUnavailableException(UNAVAILABLE);
            }
            JsonNode skillNode = item.get("skill");
            if (skillNode == null || !skillNode.isObject()) {
                log.error("Phần tử kỹ năng ứng viên từ profile-service thiếu đối tượng skill");
                throw new ExternalUnavailableException(UNAVAILABLE);
            }
            JsonNode idNode = skillNode.get("id");
            JsonNode codeNode = skillNode.get("code");
            JsonNode nameNode = skillNode.get("name");
            if (idNode == null || !idNode.isTextual()
                    || codeNode == null || !codeNode.isTextual()
                    || nameNode == null || !nameNode.isTextual()) {
                log.error("Phần tử kỹ năng ứng viên từ profile-service thiếu trường bắt buộc hoặc sai kiểu dữ liệu");
                throw new ExternalUnavailableException(UNAVAILABLE);
            }
            final UUID id;
            try {
                id = UUID.fromString(idNode.asText());
            } catch (IllegalArgumentException e) {
                log.error("Phần tử kỹ năng ứng viên từ profile-service có skill.id không hợp lệ");
                throw new ExternalUnavailableException(UNAVAILABLE);
            }
            BigDecimal verifiedScore = readNullableScore(item, "verifiedScore");
            BigDecimal selfScore = readNullableScore(item, "selfScore");
            skills.add(new OwnSkill(id, codeNode.asText(), nameNode.asText(), verifiedScore, selfScore));
        }
        return List.copyOf(skills);
    }

    private static BigDecimal readNullableScore(JsonNode item, String fieldName) {
        JsonNode scoreNode = item.get(fieldName);
        if (scoreNode == null || scoreNode.isNull()) {
            return null;
        }
        if (!scoreNode.isNumber()) {
            log.error("Phần tử kỹ năng ứng viên từ profile-service có {} không phải số hoặc null",
                    fieldName);
            throw new ExternalUnavailableException(UNAVAILABLE);
        }
        return scoreNode.decimalValue();
    }

    private static String safeMessage(Exception e, String bearerToken, String secretKey) {
        String message = e.getMessage();
        if (message == null || message.isBlank()) {
            return e.getClass().getSimpleName();
        }
        if (bearerToken != null && !bearerToken.isBlank()) {
            message = message.replace(bearerToken, "[REDACTED]");
            if (bearerToken.regionMatches(true, 0, "Bearer ", 0, 7) && bearerToken.length() > 7) {
                String rawToken = bearerToken.substring(7).strip();
                if (!rawToken.isEmpty()) {
                    message = message.replace(rawToken, "[REDACTED]");
                }
            }
        }
        if (secretKey != null && !secretKey.isBlank()) {
            message = message.replace(secretKey, "[REDACTED]");
        }
        return message;
    }
}
