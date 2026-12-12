package com.rikkei.jobs.recruitment.client;

import com.rikkei.jobs.recruitment.config.RecruitmentDependencyException;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;

@Component
public class HttpInternshipProgressClient implements InternshipProgressClient {
  private record Result(List<Progress> items) {}

  private final RestClient client;

  public HttpInternshipProgressClient(
      RestClient.Builder builder,
      @Value("${app.recruitment.profile-base-url}") String url,
      @Value("${app.recruitment.profile-service-key:}") String key) {
    client =
        RecruitmentHttpSupport.client(builder, url)
            .mutate()
            .defaultHeader("X-Internal-Key", key)
            .build();
  }

  public Map<Key, Progress> lookup(List<Key> keys) {
    if (keys.isEmpty()) return Map.of();
    try {
      var result =
          client
              .post()
              .uri("/internal/internships/progress")
              .body(Map.of("items", keys))
              .retrieve()
              .body(Result.class);
      if (result == null || result.items() == null) throw invalid();
      Map<Key, Progress> mapped = new HashMap<>();
      for (var item : result.items()) {
        if (item == null) throw invalid();
        var k = new Key(item.userId(), item.batchId());
        if (!keys.contains(k) || mapped.put(k, item) != null) throw invalid();
      }
      if (mapped.size() != new HashSet<>(keys).size()) throw invalid();
      return mapped;
    } catch (RestClientException e) {
      throw invalid();
    }
  }

  public Detail detail(UUID userId, String batchId, int page, int size) {
    try {
      var payload =
          client
              .post()
              .uri("/internal/internships/detail")
              .body(Map.of("userId", userId, "batchId", batchId, "page", page, "size", size))
              .retrieve()
              .body(com.fasterxml.jackson.databind.JsonNode.class);
      if (payload == null
          || !payload.isObject()
          || !payload.path("available").isBoolean()
          || !payload.has("detail")) throw invalid();
      boolean available = payload.get("available").booleanValue();
      var detail = payload.get("detail");
      if (detail.isNull()) detail = null;
      if ((available
              && (detail == null
                  || !detail.isObject()
                  || !batchId.equals(detail.path("batchId").asText())))
          || (!available && detail != null)) throw invalid();
      return new Detail(available, detail);
    } catch (RestClientException ex) {
      throw invalid();
    }
  }

  private RecruitmentDependencyException invalid() {
    return new RecruitmentDependencyException(
        503, "EXTERNAL_UNAVAILABLE", "Không tải được tiến độ IOC");
  }
}
