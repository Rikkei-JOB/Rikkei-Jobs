package com.rikkei.jobs.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.identity.entity.User;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;

@TestPropertySource(properties = {
    "app.evaluation.session-secret=identity-evaluation-test-secret-with-32-bytes",
    "app.evaluation.internal-key=test-key"
})
class InternalEvaluationIdentityApiTest extends InternalUserApiTest {
    private static final String ROOT = "/internal/evaluation-identities/";

    @Test
    void candidateLookupRequiresInternalKeyAndResolvesLmsId() throws Exception {
        User candidate = user("intern@example.test", Role.CANDIDATE);
        candidate.setLmsUserId("lms-sv-tt04");
        candidate = users.saveAndFlush(candidate);

        request("candidate", Map.of("lmsUserId", "lms-sv-tt04"), null)
                .andExpect(status().isUnauthorized());
        request("candidate", Map.of("lmsUserId", "lms-sv-tt04"), "test-key")
                .andExpect(status().isOk()).andExpect(jsonPath("$.userId").value(candidate.getId().toString()));
    }

    @Test
    void mentorBootstrapMatchesNormalizedEmailAndDisallowsOtherRoles() throws Exception {
        String first = request("mentor", Map.of("mentorEmail", "Mentor@example.test"), "test-key")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String second = request("mentor", Map.of("mentorEmail", "mentor@example.test"), "test-key")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(first).isEqualTo(second);
        assertThat(users.findByEmail("mentor@example.test").orElseThrow().getRole()).isEqualTo(Role.MENTOR);

        users.saveAndFlush(user("staff@example.test", Role.STAFF));
        request("mentor", Map.of("mentorEmail", "staff@example.test"), "test-key")
                .andExpect(status().isConflict());
    }

    @Test
    void mentorEmailLookupRequiresKeyAndActiveMentor() throws Exception {
        User mentor = users.saveAndFlush(user("assigned@example.test", Role.MENTOR));
        String path = ROOT + "mentor/" + mentor.getId();
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        mvc.perform(get(path).header("X-Internal-Key", "test-key"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.email").value("assigned@example.test"));
        mentor.setLockedAt(Instant.now());
        users.saveAndFlush(mentor);
        mvc.perform(get(path).header("X-Internal-Key", "test-key")).andExpect(status().isForbidden());
    }

    @Test
    void sessionIsBoundedByLinkAndRejectedByNormalJwtVerifier() throws Exception {
        User mentor = users.saveAndFlush(user("mentor@example.test", Role.MENTOR));
        Instant linkExpiry = Instant.now().plusSeconds(300).truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        var body = Map.of("mentorId", mentor.getId(), "evaluationId", UUID.randomUUID(),
                "linkId", UUID.randomUUID(), "linkExpiresAt", linkExpiry);
        String response = request("session", body, "test-key")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        var session = json.readTree(response);
        assertThat(Instant.parse(session.get("expiresAt").asText())).isEqualTo(linkExpiry);
        assertThat(jwtUtils.validateJwtToken(session.get("accessToken").asText(), new MockHttpServletRequest()))
                .isFalse();

        mentor.setLockedAt(Instant.now());
        users.saveAndFlush(mentor);
        request("session", body, "test-key").andExpect(status().isForbidden());
    }

    private ResultActions request(String operation, Object body, String key) throws Exception {
        var request = post(ROOT + operation).contentType("application/json").content(json.writeValueAsString(body));
        if (key != null) {
            request.header("X-Internal-Key", key);
        }
        return mvc.perform(request);
    }

    private User user(String email, Role role) {
        var user = new User();
        user.setEmail(email);
        user.setFullName(email);
        user.setRole(role);
        return user;
    }
}
