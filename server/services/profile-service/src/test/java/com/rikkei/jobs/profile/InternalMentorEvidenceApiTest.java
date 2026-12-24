package com.rikkei.jobs.profile;

import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.profile.repository.SkillEvidenceRepository;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:dg01_mentor_api;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa", "spring.datasource.password=",
    "app.jwt.secret=test_secret_test_secret_test_secret_test_secret",
    "app.profile.internal-service-key=mentor-test",
    "logging.level.root=WARN", "debug=false"
})
@AutoConfigureMockMvc
class InternalMentorEvidenceApiTest {
    private static final String BODY = "{\"evaluationRef\":\"ev-api\",\"records\":[{\"skillCode\":\"JAVA\","
        + "\"score\":90,\"weight\":1,\"title\":\"Mentor JAVA\",\"recordedAt\":\"2026-11-20T08:00:00Z\","
        + "\"sourceRef\":\"ev-api:java\"}]}";

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired SkillEvidenceRepository evidences;

    private String bearer(Role role) {
        return "Bearer " + jwt.generateJwtToken(UUID.randomUUID(), role, null);
    }

    private static String path(UUID user) { return "/internal/profiles/" + user + "/mentor-skills"; }

    @Test void wrongOrMissingKeyIs401() throws Exception {
        UUID user = UUID.randomUUID();
        mvc.perform(post(path(user)).contentType(MediaType.APPLICATION_JSON).content(BODY)
                .header("Authorization", bearer(Role.MENTOR)).header("X-Internal-Key", "wrong"))
            .andExpect(status().isUnauthorized());
        mvc.perform(post(path(user)).contentType(MediaType.APPLICATION_JSON).content(BODY)
                .header("Authorization", bearer(Role.MENTOR)))
            .andExpect(status().isUnauthorized());
        assertThat(evidences.findAllByUserId(user)).isEmpty();
    }

    @Test void scopedRouteDoesNotAcceptLegacyKeyWithoutEvaluationKey() throws Exception {
        UUID user = UUID.randomUUID();
        mvc.perform(post("/internal/profiles/" + user + "/assessment-mentor-skills")
                .contentType(MediaType.APPLICATION_JSON).content(BODY)
                .header("X-Internal-Key", "mentor-test"))
            .andExpect(status().isUnauthorized());
        assertThat(evidences.findAllByUserId(user)).isEmpty();
    }

    @Test void nonMentorRoleIs403() throws Exception {
        mvc.perform(post(path(UUID.randomUUID())).contentType(MediaType.APPLICATION_JSON).content(BODY)
                .header("Authorization", bearer(Role.CANDIDATE)).header("X-Internal-Key", "mentor-test"))
            .andExpect(status().isForbidden());
    }

    @Test void validCallWritesEvidence() throws Exception {
        UUID user = UUID.randomUUID();
        mvc.perform(post(path(user)).contentType(MediaType.APPLICATION_JSON).content(BODY)
                .header("Authorization", bearer(Role.MENTOR)).header("X-Internal-Key", "mentor-test"))
            .andExpect(status().isOk());
        assertThat(evidences.findAllByUserId(user)).singleElement()
            .satisfies(e -> assertThat(e.isVerified()).isTrue());
    }
}
