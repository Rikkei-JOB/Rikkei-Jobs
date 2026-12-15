package com.rikkei.jobs.profile;

import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:dg04_profile;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa", "spring.datasource.password=",
    "app.jwt.secret=test_secret_test_secret_test_secret_test_secret",
    "app.profile.internal-service-key=dg04-key", "app.sync.nightly-cron=-",
    "app.sync.on-open-enabled=false", "logging.level.root=WARN"
})
@AutoConfigureMockMvc
class InternalMentorEvaluationApiTest {
    private static final String LOOKUP = "{\"mentorEmail\":\"Mentor1@Example.Test\"}";
    private final UUID user = UUID.randomUUID();

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void seed() {
        jdbc.update("delete from profile.internships");
        internship(user, "B-OLD", "mentor1@example.test", "2026-01-01", "Việc đợt cũ");
        internship(user, "B-NEW", "mentor2@example.test", "2026-09-01", "Việc đợt mới");
    }

    @Test void returnsOnlyInternshipsOfTheGivenMentor() throws Exception {
        mvc.perform(post("/internal/mentor-internships").contentType(MediaType.APPLICATION_JSON).content(LOOKUP)
                .header("Authorization", bearer(Role.MENTOR)).header("X-Internal-Key", "dg04-key"))
            .andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(1)))
            .andExpect(jsonPath("$[0].batchId").value("B-OLD"))
            .andExpect(jsonPath("$[0].userId").value(user.toString()));
    }

    @Test void requiresKeyAndMentorRole() throws Exception {
        mvc.perform(post("/internal/mentor-internships").contentType(MediaType.APPLICATION_JSON).content(LOOKUP)
                .header("Authorization", bearer(Role.MENTOR)).header("X-Internal-Key", "wrong"))
            .andExpect(status().isUnauthorized());
        mvc.perform(get("/internal/profiles/{id}/evaluation-summary", user)
                .header("Authorization", bearer(Role.HR)).header("X-Internal-Key", "dg04-key"))
            .andExpect(status().isForbidden());
    }

    @Test void summaryUsesRequestedBatchOrLatestAndOnlyVerifiedSkills() throws Exception {
        UUID java = jdbc.queryForObject("select id from profile.skills where code='JAVA'", UUID.class);
        UUID sql = jdbc.queryForObject("select id from profile.skills where code='SQL'", UUID.class);
        score(java, 80, null);
        score(sql, null, 90);
        summary("B-OLD").andExpect(jsonPath("$.internship.tasks[0].title").value("Việc đợt cũ"))
            .andExpect(jsonPath("$.internship.taskCount").value(1))
            .andExpect(jsonPath("$.skills", hasSize(1))).andExpect(jsonPath("$.skills[0].code").value("JAVA"));
        summary(null).andExpect(jsonPath("$.internship.batchId").value("B-NEW"));
    }

    private org.springframework.test.web.servlet.ResultActions summary(String batch) throws Exception {
        var request = get("/internal/profiles/{id}/evaluation-summary", user)
            .header("Authorization", bearer(Role.MENTOR)).header("X-Internal-Key", "dg04-key");
        if (batch != null) request.param("batchId", batch);
        return mvc.perform(request).andExpect(status().isOk());
    }

    private String bearer(Role role) {
        return "Bearer " + jwt.generateJwtToken(UUID.randomUUID(), role, null);
    }

    private void score(UUID skill, Integer verified, Integer self) {
        jdbc.update("insert into profile.skill_scores(user_id,skill_id,verified_score,self_score,level,updated_at)"
            + " values(?,?,?,?,?,current_timestamp)", user, skill, verified, self, verified == null ? null : "GOOD");
    }

    private void internship(UUID userId, String batch, String mentor, String start, String task) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into profile.internships(id,user_id,batch_id,batch_name,mentor_email,start_date,synced_at)"
            + " values(?,?,?,?,?,cast(? as date),current_timestamp)", id, userId, batch, batch, mentor, start);
        jdbc.update("insert into profile.internship_tasks(id,internship_id,external_task_id,title,accepted_score,accepted_at)"
            + " values(?,?,?,?,8.5,current_timestamp)", UUID.randomUUID(), id, "T1", task);
    }
}
