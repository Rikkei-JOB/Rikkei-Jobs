package com.rikkei.jobs.company.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.rikkei.jobs.company.config.AppProperties;
import com.rikkei.jobs.company.config.exception.CompanyErrorCode;
import com.rikkei.jobs.company.config.exception.CompanyException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** Không thử lại; mọi lỗi thành EXTERNAL_UNAVAILABLE để cột "Ứng viên" hiện "—" chứ không làm vỡ bảng JD. */
@Slf4j
@Component
public class HttpApplicationStatsClient implements ApplicationStatsClient {

    private static final String UNAVAILABLE = "Không lấy được số đơn ứng tuyển, vui lòng thử lại.";

    private final RestClient restClient;
    private final String serviceKey;

    public HttpApplicationStatsClient(AppProperties properties) {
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
    public Map<UUID, JobStats> statsFor(List<UUID> jobIds, String authorization) {
        if (serviceKey == null || serviceKey.isBlank()) {
            log.error("Thiếu app.internal.service-key, không gọi được recruitment-service");
            throw unavailable();
        }
        if (jobIds == null || jobIds.isEmpty()) {
            return Map.of();
        }
        try {
            JsonNode body = restClient.get()
                    .uri(uri -> uri.path("/internal/applications/stats")
                            .queryParam("jobIds", jobIds.stream().map(UUID::toString)
                                    .collect(Collectors.joining(",")))
                            .build())
                    .header("X-Internal-Key", serviceKey)
                    .header(HttpHeaders.AUTHORIZATION, authorization)
                    .retrieve()
                    .body(JsonNode.class);
            if (body == null || !body.path("items").isArray()) {
                log.error("recruitment-service trả thống kê đơn sai định dạng");
                throw unavailable();
            }
            Map<UUID, JobStats> result = new LinkedHashMap<>();
            for (JsonNode node : body.get("items")) {
                Map<String, Long> counts = new LinkedHashMap<>();
                node.path("counts").fields()
                    .forEachRemaining(e -> counts.put(e.getKey(), e.getValue().asLong()));
                result.put(UUID.fromString(node.get("jobId").asText()),
                        new JobStats(counts, node.path("invitedCount").asLong(),
                                node.path("appliedFromInviteCount").asLong(), node.path("totalApplications").asLong()));
            }
            return result;
        } catch (CompanyException e) {
            throw e;
        } catch (Exception e) {
            log.error("Không lấy được thống kê đơn ở recruitment-service: {}", e.getMessage());
            throw unavailable();
        }
    }

    private static CompanyException unavailable() {
        return new CompanyException(CompanyErrorCode.EXTERNAL_UNAVAILABLE, UNAVAILABLE);
    }
}
