package com.rikkei.jobs.assessment.service;

import com.rikkei.jobs.assessment.dto.response.InternshipFeedbackResponse;
import com.rikkei.jobs.assessment.dto.response.InternshipFeedbackResponse.Comment;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.client.*;

@Service
public class InternshipFeedbackService {
  private final JdbcTemplate jdbc;
  private final RestClient identity;
  private final String key;

  record Identity(UUID userId, String fullName, String role) {}

  record Row(UUID mentorId, String comment, java.time.Instant submittedAt) {}

  public InternshipFeedbackService(
      @org.springframework.context.annotation.Lazy JdbcTemplate jdbc,
      @Value("${app.identity.base-url:http://localhost:8081}") String url,
      @Value("${app.internal.service-key:}") String key) {
    this.jdbc = jdbc;
    this.key = key;
    var factory = new SimpleClientHttpRequestFactory();
    factory.setConnectTimeout(1000);
    factory.setReadTimeout(2000);
    identity = RestClient.builder().baseUrl(url).requestFactory(factory).build();
  }

  public InternshipFeedbackResponse lookup(UUID userId, String pmBatchId) {
    var mapping =
        jdbc.query(
            "SELECT evaluation_batch_id FROM assessment.internship_batch_links WHERE pm_batch_id=?",
            (rs, n) -> rs.getObject(1, UUID.class),
            pmBatchId);
    if (mapping.isEmpty()) return new InternshipFeedbackResponse("UNLINKED", List.of());
    var rows =
        jdbc
            .query(
                "SELECT mentor_id,overall_comment,submitted_at FROM assessment.evaluations WHERE"
                    + " user_id=? AND batch_id=? AND context='INTERNSHIP' AND status='SUBMITTED'"
                    + " AND overall_comment IS NOT NULL AND TRIM(overall_comment)<>'' ORDER BY"
                    + " submitted_at DESC,id",
                (rs, n) ->
                    new Row(
                        rs.getObject(1, UUID.class),
                        rs.getString(2),
                        rs.getTimestamp(3).toInstant()),
                userId,
                mapping.getFirst())
            .stream()
            .filter(row -> !row.comment().isBlank())
            .toList();
    Map<UUID, String> names = new HashMap<>();
    var ids = rows.stream().map(Row::mentorId).distinct().toList();
    for (int offset = 0; offset < ids.size(); offset += 100) {
      try {
        var result =
            identity
                .post()
                .uri("/internal/users/lookup")
                .header("X-Internal-Key", key)
                .body(Map.of("userIds", ids.subList(offset, Math.min(offset + 100, ids.size()))))
                .retrieve()
                .body(Identity[].class);
        if (result != null)
          for (var person : result)
            if (person != null
                && ids.contains(person.userId())
                && "MENTOR".equals(person.role())
                && person.fullName() != null
                && !person.fullName().contains("@")) names.put(person.userId(), person.fullName());
      } catch (RestClientException ignored) {
        /* Names are optional; never substitute email. */
      }
    }
    return new InternshipFeedbackResponse(
        "AVAILABLE",
        rows.stream()
            .map(
                r ->
                    new Comment(
                        names.getOrDefault(r.mentorId(), "Chưa có thông tin mentor"),
                        r.comment(),
                        r.submittedAt()))
            .toList());
  }
}
