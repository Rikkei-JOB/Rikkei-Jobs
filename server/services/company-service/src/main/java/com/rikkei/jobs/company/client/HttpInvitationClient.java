package com.rikkei.jobs.company.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.rikkei.jobs.company.config.AppProperties;
import com.rikkei.jobs.company.config.exception.CompanyErrorCode;
import com.rikkei.jobs.company.config.exception.CompanyException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Không thử lại. 409 từ recruitment được chuyển nguyên mã sang CompanyErrorCode; mọi lỗi khác thành
 * EXTERNAL_UNAVAILABLE, không bao giờ 500.
 */
@Slf4j
@Component
public class HttpInvitationClient implements InvitationClient {

    private static final String UNAVAILABLE = "Không gửi được lời mời, vui lòng thử lại.";

    private final RestClient restClient;
    private final String serviceKey;

    public HttpInvitationClient(AppProperties properties) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(5));
        this.restClient = RestClient.builder()
                .baseUrl(properties.getRecruitment().getBaseUrl())
                .requestFactory(factory)
                .build();
        this.serviceKey = properties.getInternal().getServiceKey();
    }

    @Override
    public Created create(CreateRequest request, String authorization) {
        requireKey();
        try {
            JsonNode body = restClient.post()
                    .uri("/internal/invitations")
                    .header("X-Internal-Key", serviceKey)
                    .header(HttpHeaders.AUTHORIZATION, authorization)
                    .body(request)
                    .exchange((req, response) -> {
                        if (response.getStatusCode().value() == 409) {
                            throw conflict(response.bodyTo(JsonNode.class));
                        }
                        if (!response.getStatusCode().is2xxSuccessful()) {
                            throw failed(response.getStatusCode());
                        }
                        return response.bodyTo(JsonNode.class);
                    });
            if (body == null || !body.hasNonNull("invitationId")) {
                log.error("recruitment-service trả lời mời sai định dạng");
                throw unavailable();
            }
            return new Created(UUID.fromString(body.get("invitationId").asText()),
                    body.path("status").asText("SENT"));
        } catch (CompanyException e) {
            throw e;
        } catch (Exception e) {
            log.error("Không gửi được lời mời sang recruitment-service: {}", e.getMessage());
            throw unavailable();
        }
    }

    @Override
    public InvitabilityResult invitability(InvitabilityRequest request, String authorization) {
        requireKey();
        try {
            JsonNode body = restClient.post()
                    .uri("/internal/invitations/invitability")
                    .header("X-Internal-Key", serviceKey)
                    .header(HttpHeaders.AUTHORIZATION, authorization)
                    .body(request)
                    .retrieve()
                    .body(JsonNode.class);
            if (body == null || !body.path("items").isArray()) {
                log.error("recruitment-service trả kết quả invitability sai định dạng");
                throw unavailable();
            }
            Map<UUID, Invitability> byUser = new LinkedHashMap<>();
            for (JsonNode node : body.get("items")) {
                byUser.put(UUID.fromString(node.get("userId").asText()),
                        new Invitability(node.path("invitable").asBoolean(false),
                                node.hasNonNull("reason") ? node.get("reason").asText() : null,
                                node.path("applied").asBoolean(false)));
            }
            return new InvitabilityResult(byUser, body.path("quotaFull").asBoolean(false));
        } catch (CompanyException e) {
            throw e;
        } catch (Exception e) {
            log.error("Không hỏi được quyền mời ở recruitment-service: {}", e.getMessage());
            throw unavailable();
        }
    }

    /** Mã 409 của recruitment đi thẳng sang mã tương ứng của company, giữ nguyên câu trung tính. */
    private static CompanyException conflict(JsonNode body) {
        String code = body == null ? null : body.path("code").asText(null);
        try {
            return new CompanyException(CompanyErrorCode.valueOf(code));
        } catch (IllegalArgumentException | NullPointerException e) {
            return new CompanyException(CompanyErrorCode.INVITE_NOT_ACCEPTING);
        }
    }

    private void requireKey() {
        if (serviceKey == null || serviceKey.isBlank()) {
            log.error("Thiếu app.internal.service-key, không gọi được recruitment-service");
            throw unavailable();
        }
    }

    private static CompanyException failed(HttpStatusCode status) {
        log.error("recruitment-service trả mã {} khi xử lý lời mời", status.value());
        return unavailable();
    }

    private static CompanyException unavailable() {
        return new CompanyException(CompanyErrorCode.EXTERNAL_UNAVAILABLE, UNAVAILABLE);
    }
}
