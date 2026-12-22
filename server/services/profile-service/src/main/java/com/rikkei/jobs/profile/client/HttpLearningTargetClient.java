package com.rikkei.jobs.profile.client;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.http.converter.HttpMessageConversionException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class HttpLearningTargetClient implements LearningTargetClient {
  private static final Set<String> ALLOWED_TARGET_TYPES = Set.of("POSITION", "JOB");

  private final RestClient client;
  private final String key;

  public HttpLearningTargetClient(
      @Value("${app.profile.learning-base-url:http://localhost:8084}") String url,
      @Value("${app.profile.internal-service-key:}") String key) {
    this.key = key;
    var factory = new SimpleClientHttpRequestFactory();
    factory.setConnectTimeout(1000);
    factory.setReadTimeout(2000);
    this.client = RestClient.builder().baseUrl(url).requestFactory(factory).build();
  }

  @Override
  public Optional<LearningTarget> find(UUID userId) {
    if (key == null || key.isBlank() || userId == null) {
      return Optional.empty();
    }
    try {
      var result =
          client
              .get()
              .uri("/internal/users/{userId}/target-skills", userId)
              .header("X-Internal-Key", key)
              .retrieve()
              .body(LearningTarget.class);
      if (!isValid(result)) {
        return Optional.empty();
      }
      return Optional.of(
          new LearningTarget(
              result.targetType(), result.targetName(), List.copyOf(result.skillIds())));
    } catch (RestClientException | HttpMessageConversionException ex) {
      return Optional.empty();
    }
  }

  private static boolean isValid(LearningTarget result) {
    if (result == null) {
      return false;
    }
    String type = result.targetType();
    if (type != null && !ALLOWED_TARGET_TYPES.contains(type)) {
      return false;
    }
    if (result.skillIds() == null || result.skillIds().stream().anyMatch(Objects::isNull)) {
      return false;
    }
    if ("POSITION".equals(type)
        && (result.targetName() == null || result.targetName().isBlank())) {
      return false;
    }
    return true;
  }
}
