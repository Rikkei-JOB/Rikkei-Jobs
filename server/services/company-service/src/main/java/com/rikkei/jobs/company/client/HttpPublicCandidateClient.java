package com.rikkei.jobs.company.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.rikkei.jobs.company.config.AppProperties;
import com.rikkei.jobs.company.config.exception.CompanyErrorCode;
import com.rikkei.jobs.company.config.exception.CompanyException;
import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** Không thử lại; mọi lỗi (kể cả khoá cấu hình rỗng) đều thành EXTERNAL_UNAVAILABLE, không bao giờ 500. */
@Slf4j
@Component
public class HttpPublicCandidateClient implements PublicCandidateClient {

    private static final String UNAVAILABLE = "Không lấy được danh sách ứng viên, vui lòng thử lại.";

    private final RestClient restClient;
    private final String serviceKey;
    private final int limit;

    public HttpPublicCandidateClient(AppProperties properties) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(5));
        this.restClient = RestClient.builder()
                .baseUrl(properties.getProfile().getBaseUrl())
                .requestFactory(factory)
                .build();
        this.serviceKey = properties.getInternal().getServiceKey();
        this.limit = properties.getSearch().getCandidateLimit();
    }

    @Override
    public Result search(Set<UUID> skillIds, Set<UUID> userIds, String authorization) {
        if (serviceKey == null || serviceKey.isBlank()) {
            log.error("Thiếu app.internal.service-key, không gọi được profile-service");
            throw unavailable();
        }
        try {
            JsonNode body = restClient.get()
                    .uri(uri -> {
                        var builder = uri.path("/internal/profiles/public-candidates")
                                .queryParam("limit", limit);
                        if (skillIds != null && !skillIds.isEmpty()) {
                            builder.queryParam("skillIds", join(skillIds));
                        }
                        if (userIds != null && !userIds.isEmpty()) {
                            builder.queryParam("userIds", join(userIds));
                        }
                        return builder.build();
                    })
                    .header("X-Internal-Key", serviceKey)
                    .header(HttpHeaders.AUTHORIZATION, authorization)
                    .retrieve()
                    .body(JsonNode.class);
            if (body == null || !body.path("items").isArray()) {
                log.error("profile-service trả danh sách ứng viên sai định dạng");
                throw unavailable();
            }
            List<Candidate> items = new ArrayList<>();
            for (JsonNode node : body.get("items")) {
                items.add(toCandidate(node));
            }
            return new Result(items, body.path("truncated").asBoolean(false));
        } catch (CompanyException e) {
            throw e;
        } catch (Exception e) {
            log.error("Không lấy được danh sách ứng viên công khai: {}", e.getMessage());
            throw unavailable();
        }
    }

    @Override
    public Changes changes(Instant since, UUID afterUserId, String authorization) {
        if (serviceKey == null || serviceKey.isBlank()) {
            log.error("Thiếu app.internal.service-key, không gọi được profile-service");
            throw unavailable();
        }
        try {
            JsonNode body = restClient.get()
                    .uri(uri -> {
                        var builder = uri.path("/internal/profiles/public-candidates/changes")
                                .queryParam("since", since.toString())
                                .queryParam("limit", limit);
                        if (afterUserId != null) {
                            builder.queryParam("afterUserId", afterUserId);
                        }
                        return builder.build();
                    })
                    .header("X-Internal-Key", serviceKey)
                    .header(HttpHeaders.AUTHORIZATION, authorization)
                    .retrieve()
                    .body(JsonNode.class);
            if (body == null || !body.path("items").isArray()) {
                log.error("profile-service trả danh sách thay đổi sai định dạng");
                throw unavailable();
            }
            List<Change> items = new ArrayList<>();
            for (JsonNode node : body.get("items")) {
                Candidate c = toCandidate(node);
                items.add(new Change(c.userId(), Instant.parse(node.get("changedAt").asText()),
                        node.path("publicCandidate").asBoolean(false), c.fullName(), c.avatarUrl(), c.headline(),
                        c.program(), c.className(), c.verifiedScores()));
            }
            return new Changes(items, body.path("hasMore").asBoolean(false));
        } catch (CompanyException e) {
            throw e;
        } catch (Exception e) {
            log.error("Không lấy được thay đổi ứng viên công khai: {}", e.getMessage());
            throw unavailable();
        }
    }

    private static Candidate toCandidate(JsonNode node) {
        Map<UUID, BigDecimal> scores = new LinkedHashMap<>();
        for (JsonNode skill : node.path("skills")) {
            if (skill.hasNonNull("skillId") && skill.hasNonNull("verifiedScore")) {
                scores.put(UUID.fromString(skill.get("skillId").asText()),
                        skill.get("verifiedScore").decimalValue());
            }
        }
        return new Candidate(UUID.fromString(node.get("userId").asText()),
                node.path("fullName").asText(null), node.path("avatarUrl").asText(null),
                node.path("headline").asText(null), node.path("program").asText(null),
                node.path("className").asText(null), scores);
    }

    private static String join(Set<UUID> ids) {
        return ids.stream().map(UUID::toString).collect(Collectors.joining(","));
    }

    private static CompanyException unavailable() {
        return new CompanyException(CompanyErrorCode.EXTERNAL_UNAVAILABLE, UNAVAILABLE);
    }
}
