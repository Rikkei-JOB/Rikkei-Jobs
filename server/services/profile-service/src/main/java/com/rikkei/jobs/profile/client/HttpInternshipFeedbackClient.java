package com.rikkei.jobs.profile.client;

import com.rikkei.jobs.profile.dto.InternshipDetailResponse.MentorFeedback;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;

@Component
public class HttpInternshipFeedbackClient implements InternshipFeedbackClient {
  private final RestClient client;
  private final String key;

  public HttpInternshipFeedbackClient(
      @Value("${app.profile.assessment-base-url:http://localhost:8087}") String url,
      @Value("${app.profile.internal-service-key:}") String key) {
    this.key = key;
    var f = new SimpleClientHttpRequestFactory();
    f.setConnectTimeout(1000);
    f.setReadTimeout(3000);
    client = RestClient.builder().baseUrl(url).requestFactory(f).build();
  }

  public MentorFeedback lookup(UUID userId, String pmBatchId) {
    if (key.isBlank()) return MentorFeedback.unavailable();
    try {
      var result =
          client
              .post()
              .uri("/internal/internships/feedback")
              .header("X-Internal-Key", key)
              .body(Map.of("userId", userId, "pmBatchId", pmBatchId))
              .retrieve()
              .body(MentorFeedback.class);
      if (result == null
          || result.items() == null
          || result.status() == null
          || !Set.of("AVAILABLE", "UNLINKED").contains(result.status()))
        return MentorFeedback.unavailable();
      if (result.items().stream()
          .anyMatch(
              item ->
                  item == null
                      || item.mentorName() == null
                      || item.overallComment() == null
                      || item.overallComment().isBlank()
                      || item.submittedAt() == null)) return MentorFeedback.unavailable();
      if ("UNLINKED".equals(result.status()) && !result.items().isEmpty())
        return MentorFeedback.unavailable();
      return result;
    } catch (RestClientException ex) {
      return MentorFeedback.unavailable();
    }
  }
}
