package com.rikkei.jobs.assessment;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(
    properties = {
      "spring.datasource.url=jdbc:h2:mem:tt03feedback;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
      "spring.datasource.username=sa",
      "spring.datasource.password=",
      "app.jwt.secret=test_secret_test_secret_test_secret_test_secret",
      "app.internal.service-key=tt03-key",
      "logging.level.root=WARN"
    })
@AutoConfigureMockMvc
class InternalInternshipFeedbackApiTest {
  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  UUID user = UUID.randomUUID(), batch = UUID.randomUUID();

  String body(String code) {
    return "{\"userId\":\"" + user + "\",\"pmBatchId\":\"" + code + "\"}";
  }

  @Test
  void requiresKeyAndDistinguishesUnlinked() throws Exception {
    mvc.perform(
            post("/internal/internships/feedback")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body("UNKNOWN")))
        .andExpect(status().isUnauthorized());
    mvc.perform(
            post("/internal/internships/feedback")
                .header("X-Internal-Key", "wrong")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body("UNKNOWN")))
        .andExpect(status().isUnauthorized());
    mvc.perform(
            post("/internal/internships/feedback")
                .header("X-Internal-Key", "tt03-key")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body("UNKNOWN")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("UNLINKED"));
  }

  @Test
  void includesOnlySubmittedCommentsForExactUserAndMappedBatch() throws Exception {
    String code = "PM-" + batch;
    jdbc.update("INSERT INTO assessment.internship_batch_links (evaluation_batch_id,pm_batch_id) VALUES (?,?)", batch, code);
    row(user, batch, "SUBMITTED", "INTERNSHIP", "First", 1);
    row(user, batch, "SUBMITTED", "INTERNSHIP", "Latest", 2);
    row(user, batch, "DRAFT", "INTERNSHIP", "Draft", 3);
    row(user, batch, "SUBMITTED", "INTERVIEW", "Interview", 3);
    row(UUID.randomUUID(), batch, "SUBMITTED", "INTERNSHIP", "Other user", 3);
    row(user, UUID.randomUUID(), "SUBMITTED", "INTERNSHIP", "Other batch", 3);
    row(user, batch, "SUBMITTED", "INTERNSHIP", " ", 4);
    row(user, batch, "SUBMITTED", "INTERNSHIP", "\t\n", 4);
    mvc.perform(
            post("/internal/internships/feedback")
                .header("X-Internal-Key", "tt03-key")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(code)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("AVAILABLE"))
        .andExpect(jsonPath("$.items.length()").value(2))
        .andExpect(jsonPath("$.items[0].overallComment").value("Latest"))
        .andExpect(jsonPath("$.items[1].overallComment").value("First"));
  }

  void row(UUID u, UUID b, String status, String context, String comment, int day) {
    jdbc.update(
        "INSERT INTO"
            + " assessment.evaluations(id,template_id,user_id,mentor_id,context,batch_id,internship_batch_key,status,overall_comment,submitted_at,created_at,updated_at)"
            + " VALUES (?,?,?,?,?,?,?,?,?,?,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)",
        UUID.randomUUID(),
        UUID.fromString("a1000000-0000-0000-0000-000000000001"),
        u,
        UUID.randomUUID(),
        context,
        b,
        "INTERNSHIP".equals(context) ? b : null,
        status,
        comment,
        java.sql.Timestamp.valueOf("2026-12-0" + day + " 10:00:00"));
  }
}
