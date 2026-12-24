package com.rikkei.jobs.profile;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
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
      "spring.datasource.url=jdbc:h2:mem:tt03detail;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
      "spring.datasource.username=sa",
      "spring.datasource.password=",
      "app.jwt.secret=test_secret_test_secret_test_secret_test_secret",
      "app.profile.internal-service-key=tt03-key",
      "app.sync.nightly-cron=-",
      "app.sync.on-open-enabled=false",
      "logging.level.root=WARN"
    })
@AutoConfigureMockMvc
class InternshipDetailApiTest {
  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired JwtUtils jwt;
  UUID owner, id;
  String bearer;

  @BeforeEach
  void setup() {
    owner = UUID.randomUUID();
    id = UUID.randomUUID();
    bearer = token(owner);
    jdbc.update(
        "INSERT INTO"
            + " profile.candidate_profiles(user_id,full_name,email,phone,program,class_code,course_name,summary,visibility,updated_at)"
            + " VALUES"
            + " (?,'Candidate','candidate@test.local','','Java','JV01','2026','','PRIVATE',CURRENT_TIMESTAMP)",
        owner);
    jdbc.update(
        "INSERT INTO"
            + " profile.internships(id,user_id,batch_id,start_date,end_date,mentor_email,synced_at)"
            + " VALUES"
            + " (?,?,'PM-TT03','2026-09-07','2026-10-30','mentor@example.test',CURRENT_TIMESTAMP)",
        id,
        owner);
    jdbc.update(
        "INSERT INTO"
            + " profile.internship_tasks(id,internship_id,external_task_id,title,accepted_score,accepted_at)"
            + " VALUES (?,?,'TASK','Task',0,'2026-09-27 18:00:00+00')",
        UUID.randomUUID(),
        id);
  }

  String token(UUID user) {
    return "Bearer " + jwt.generateJwtToken(user, Role.CANDIDATE, null);
  }

  String url() {
    return "/profiles/" + owner + "/internships/" + id;
  }

  @Test
  void ownerPrivateAndPublicViewerWithPaginationAndSummary() throws Exception {
    mvc.perform(get(url()).header("Authorization", bearer))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
        .andExpect(jsonPath("$.summary.acceptedTaskCount").value(1))
        .andExpect(jsonPath("$.summary.provisionalScore").value(0))
        .andExpect(jsonPath("$.tasks.items[0].title").value("Task"))
        .andExpect(jsonPath("$.mentorFeedback.status").value("UNAVAILABLE"));
    mvc.perform(get(url()).header("Authorization", token(UUID.randomUUID())))
        .andExpect(status().isNotFound());
    jdbc.update(
        "UPDATE profile.candidate_profiles SET visibility='PUBLIC',consent_at=CURRENT_TIMESTAMP"
            + " WHERE user_id=?",
        owner);
    jdbc.update("UPDATE profile.internships SET final_score=0 WHERE id=?", id);
    mvc.perform(get(url() + "?page=2&size=1").header("Authorization", token(UUID.randomUUID())))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("COMPLETED"))
        .andExpect(jsonPath("$.tasks.items.length()").value(0))
        .andExpect(jsonPath("$.tasks.total").value(1));
  }

  @Test
  void validatesOwnerAuthenticationAndPage() throws Exception {
    mvc.perform(get(url())).andExpect(status().isUnauthorized());
    mvc.perform(get(url() + "?size=101").header("Authorization", bearer))
        .andExpect(status().isBadRequest());
    mvc.perform(
            get("/profiles/" + UUID.randomUUID() + "/internships/" + id)
                .header("Authorization", bearer))
        .andExpect(status().isNotFound());
  }

  @Test
  void internalRequiresKeyAndReturnsOnlyRequestedPeriod() throws Exception {
    String input =
        "{\\\"userId\\\":\\\""
            + owner
            + "\\\",\\\"batchId\\\":\\\"PM-TT03\\\",\\\"page\\\":1,\\\"size\\\":20}";
    input = input.replace("\\\"", "\"");
    mvc.perform(
            post("/internal/internships/detail")
                .contentType(MediaType.APPLICATION_JSON)
                .content(input))
        .andExpect(status().isUnauthorized());
    mvc.perform(
            post("/internal/internships/detail")
                .header("X-Internal-Key", "tt03-key")
                .contentType(MediaType.APPLICATION_JSON)
                .content(input))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.available").value(true))
        .andExpect(jsonPath("$.detail.id").value(id.toString()));
    mvc.perform(
            post("/internal/internships/detail")
                .header("X-Internal-Key", "tt03-key")
                .contentType(MediaType.APPLICATION_JSON)
                .content(input.replace("PM-TT03", "OTHER")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.available").value(false));
  }
}
