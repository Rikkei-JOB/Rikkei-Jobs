package com.rikkei.jobs.assessment.client;

import com.fasterxml.jackson.databind.JsonNode;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/**
 * Gọi learning-service lấy mục tiêu hiện tại của ứng viên. Không thử lại; mọi sự cố của
 * learning-service chỉ làm rơi về {@link Optional#empty()} hoặc {@code positionCode = null} để
 * request tự đánh giá vẫn rơi về khung mặc định.
 */
@Slf4j
@Component
public class HttpLearningClient implements LearningClient {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(5);

    private final RestClient restClient;

    @Autowired
    public HttpLearningClient(@Value("${app.learning.base-url}") String baseUrl) {
        this(baseUrl, CONNECT_TIMEOUT, READ_TIMEOUT);
    }

    HttpLearningClient(String baseUrl, Duration connectTimeout, Duration readTimeout) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(connectTimeout).build());
        factory.setReadTimeout(readTimeout);
        this.restClient = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    }

    @Override
    public Optional<LearningTarget> currentTarget(String bearerToken) {
        JsonNode body;
        try {
            body = restClient.get()
                    .uri("/me/target")
                    .headers(headers -> {
                        if (bearerToken != null) {
                            headers.set(HttpHeaders.AUTHORIZATION, bearerToken);
                        }
                    })
                    .retrieve()
                    .body(JsonNode.class);
        } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
        } catch (Exception e) {
            log.warn("Không lấy được mục tiêu ứng viên từ learning-service: {}", safeMessage(e, bearerToken));
            return Optional.empty();
        }

        if (body == null || !body.isObject()) {
            log.warn("learning-service trả phản hồi /me/target không đúng định dạng đối tượng JSON");
            return Optional.empty();
        }

        String type = textOrNull(body, "type");
        String name = textOrNull(body, "name");
        if ("JOB".equals(type)) {
            return Optional.of(new LearningTarget("JOB", name, null));
        }
        if ("POSITION".equals(type)) {
            String targetId = textOrNull(body, "id");
            String positionCode = resolvePositionCode(targetId, bearerToken);
            return Optional.of(new LearningTarget("POSITION", name, positionCode));
        }

        log.warn("learning-service trả loại mục tiêu không hỗ trợ: {}", type);
        return Optional.empty();
    }

    private String resolvePositionCode(String targetId, String bearerToken) {
        if (targetId == null || targetId.isBlank()) {
            log.warn("learning-service trả mục tiêu POSITION nhưng thiếu id");
            return null;
        }

        JsonNode positions;
        try {
            positions = restClient.get()
                    .uri("/target-positions")
                    .headers(headers -> {
                        if (bearerToken != null) {
                            headers.set(HttpHeaders.AUTHORIZATION, bearerToken);
                        }
                    })
                    .retrieve()
                    .body(JsonNode.class);
        } catch (Exception e) {
            log.warn("Không lấy được danh sách vị trí mục tiêu từ learning-service: {}", safeMessage(e, bearerToken));
            return null;
        }

        if (positions == null || !positions.isArray()) {
            log.warn("learning-service trả phản hồi /target-positions không đúng định dạng mảng JSON");
            return null;
        }

        for (JsonNode item : positions) {
            if (item != null && item.isObject() && targetId.equalsIgnoreCase(textOrNull(item, "id"))) {
                String code = textOrNull(item, "code");
                return (code != null && !code.isBlank()) ? code : null;
            }
        }

        log.warn("Không tìm thấy mã vị trí cho mục tiêu id={} trong /target-positions", targetId);
        return null;
    }

    private static String textOrNull(JsonNode parent, String field) {
        JsonNode node = parent.get(field);
        return (node != null && node.isTextual()) ? node.asText() : null;
    }

    private static String safeMessage(Exception e, String bearerToken) {
        String message = e.getMessage();
        if (message == null) {
            return e.getClass().getSimpleName();
        }
        if (bearerToken != null && !bearerToken.isBlank()) {
            message = message.replace(bearerToken, "[REDACTED]");
            if (bearerToken.startsWith("Bearer ") && bearerToken.length() > 7) {
                String rawToken = bearerToken.substring(7).strip();
                if (!rawToken.isEmpty()) {
                    message = message.replace(rawToken, "[REDACTED]");
                }
            }
        }
        return message;
    }
}
