package com.rikkei.jobs.profile;

import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.profile.repository.SkillEvidenceRepository;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:dg02_self_auth;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa", "spring.datasource.password=",
    "app.jwt.secret=test_secret_test_secret_test_secret_test_secret",
    "app.profile.internal-service-key=self-test",
    "logging.level.root=WARN", "debug=false"
})
@AutoConfigureMockMvc
class InternalSelfScoresAuthApiTest {
    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired JdbcTemplate jdbc;
    @Autowired SkillEvidenceRepository evidences;
    UUID java;

    @BeforeEach void setup() {
        java = jdbc.queryForObject("select id from profile.skills where code='JAVA'", UUID.class);
    }

    private String bearer(UUID user, Role role) {
        return "Bearer " + jwt.generateJwtToken(user, role, null);
    }

    private static String path(UUID user) { return "/internal/profiles/" + user + "/self-scores"; }

    private String body() { return "[{\"skillId\":\"" + java + "\",\"score\":70}]"; }

    @Test void wrongOrMissingKeyIs401() throws Exception {
        UUID user = UUID.randomUUID();
        mvc.perform(post(path(user)).contentType(MediaType.APPLICATION_JSON).content(body())
                .header("Authorization", bearer(user, Role.CANDIDATE)).header("X-Internal-Key", "wrong"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
            .andExpect(jsonPath("$.message").isNotEmpty());
        mvc.perform(post(path(user)).contentType(MediaType.APPLICATION_JSON).content(body())
                .header("Authorization", bearer(user, Role.CANDIDATE)))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        assertThat(evidences.findAllByUserId(user)).isEmpty();
    }

    @Test void missingJwtIs401() throws Exception {
        UUID user = UUID.randomUUID();
        mvc.perform(post(path(user)).contentType(MediaType.APPLICATION_JSON).content(body())
                .header("X-Internal-Key", "self-test"))
            .andExpect(status().isUnauthorized());
        assertThat(evidences.findAllByUserId(user)).isEmpty();
    }

    @Test void nonCandidateRoleIs403() throws Exception {
        for (Role role : new Role[]{Role.MENTOR, Role.HR, Role.STAFF}) {
            UUID user = UUID.randomUUID();
            mvc.perform(post(path(user)).contentType(MediaType.APPLICATION_JSON).content(body())
                    .header("Authorization", bearer(user, role)).header("X-Internal-Key", "self-test"))
                .andExpect(status().isForbidden());
            assertThat(evidences.findAllByUserId(user)).isEmpty();
        }
    }

    @Test void pathUserIdDifferentFromJwtSubIs403AndWritesNothing() throws Exception {
        UUID userA = UUID.randomUUID();
        UUID userB = UUID.randomUUID();
        mvc.perform(post(path(userB)).contentType(MediaType.APPLICATION_JSON).content(body())
                .header("Authorization", bearer(userA, Role.CANDIDATE)).header("X-Internal-Key", "self-test"))
            .andExpect(status().isForbidden());
        assertThat(evidences.findAllByUserId(userA)).isEmpty();
        assertThat(evidences.findAllByUserId(userB)).isEmpty();
    }

    @Test void validCallWithMatchingUserIs200() throws Exception {
        UUID user = UUID.randomUUID();
        mvc.perform(post(path(user)).contentType(MediaType.APPLICATION_JSON).content(body())
                .header("Authorization", bearer(user, Role.CANDIDATE)).header("X-Internal-Key", "self-test"))
            .andExpect(status().isOk());
        assertThat(evidences.findAllByUserId(user)).singleElement()
            .satisfies(e -> assertThat(e.isVerified()).isFalse());
    }
}
