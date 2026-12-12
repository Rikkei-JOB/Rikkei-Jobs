package com.rikkei.jobs.profile.client;

import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;

@Component
public class MentorDirectoryClient {
  private final RestClient identity;
  private final String key;

  public record MentorName(String email, String fullName) {}

  public MentorDirectoryClient(
      @Value("${app.profile.identity-base-url}") String url,
      @Value("${app.profile.identity-service-key:}") String key) {
    this.key = key;
    var factory = new SimpleClientHttpRequestFactory();
    factory.setConnectTimeout(1000);
    factory.setReadTimeout(2000);
    identity = RestClient.builder().baseUrl(url).requestFactory(factory).build();
  }

  public Map<String, String> names(Collection<String> emails) {
    var valid =
        emails.stream()
            .filter(Objects::nonNull)
            .map(s -> s.strip().toLowerCase(Locale.ROOT))
            .filter(s -> !s.isBlank())
            .distinct()
            .toList();
    Map<String, String> names = new HashMap<>();
    if (key.isBlank()) return names;
    for (int offset = 0; offset < valid.size(); offset += 100) {
      try {
        var batch = valid.subList(offset, Math.min(offset + 100, valid.size()));
        var people =
            identity
                .post()
                .uri("/internal/users/mentor-names")
                .header("X-Internal-Key", key)
                .body(batch)
                .retrieve()
                .body(MentorName[].class);
        if (people != null)
          for (var person : people)
            if (person != null
                && batch.contains(person.email())
                && person.fullName() != null
                && !person.fullName().isBlank()
                && !person.fullName().contains("@")) names.put(person.email(), person.fullName());
      } catch (RestClientException ignored) {
        /* Keep public contact details private when directory is unavailable. */
      }
    }
    return names;
  }

  public String name(String email) {
    return email == null
        ? "Chưa có thông tin mentor"
        : names(List.of(email))
            .getOrDefault(email.strip().toLowerCase(Locale.ROOT), "Chưa có thông tin mentor");
  }
}
