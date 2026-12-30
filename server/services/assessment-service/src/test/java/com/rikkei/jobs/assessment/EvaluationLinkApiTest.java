package com.rikkei.jobs.assessment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.common.config.security.jwt.EvaluationSessionJwt;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:evaluation-links;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "app.evaluation.session-secret=evaluation-link-test-signing-key-at-least-32-bytes",
    "app.evaluation.service-key=pm-test-key",
    "app.evaluation.internal-key=dev-internal-key",
    "app.evaluation.web-base-url=https://jobs.example.test"
})
@AutoConfigureMockMvc
class EvaluationLinkApiTest {
    private static final String CREATE = "/integrations/pm/evaluation-links";
    private static final String REDEEM = "/evaluate/redeem";
    private static final String SECRET = "evaluation-link-test-signing-key-at-least-32-bytes";
    private static final UUID USER = UUID.fromString("0eab161a-1567-48f5-8273-1dfc9e6f6d53");
    private static final UUID MENTOR = UUID.fromString("86ef569c-0479-448e-b061-d639c8ffd533");
    private static final UUID OTHER_MENTOR = UUID.randomUUID();
    private static final UUID TEMPLATE = UUID.fromString("a1000000-0000-0000-0000-000000000001");
    private static final java.util.concurrent.atomic.AtomicInteger PROFILE_ATTEMPTS = new java.util.concurrent.atomic.AtomicInteger();
    private static final HttpServer UPSTREAM = upstream();

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired JwtUtils jwt;

    @DynamicPropertySource
    static void upstreamUrls(DynamicPropertyRegistry registry) {
        String url = "http://localhost:" + UPSTREAM.getAddress().getPort();
        registry.add("app.evaluation.pm-base-url", () -> url);
        registry.add("app.identity.base-url", () -> url);
        registry.add("app.profile.base-url", () -> url);
    }

    @AfterAll
    static void stopUpstream() {
        UPSTREAM.stop(0);
    }

    @Test
    void rejectsMissingKeyAndMismatchedAssignment() throws Exception {
        issue("TEST-UNASSIGNED", "mentor@example.test", null).andExpect(status().isUnauthorized());
        issue("TEST-UNASSIGNED", "mentor@example.test", "wrong").andExpect(status().isUnauthorized());
        issue("TEST-UNASSIGNED", "other@example.test", "pm-test-key").andExpect(status().isForbidden());
        issue("TEST-UNASSIGNED", "mentor@example.test", "pm-test-key").andExpect(status().isConflict());
    }

    @Test
    void opensCorrectBatchRejectsTamperingAndRevokesOldSessionOnReissue() throws Exception {
        UUID firstBatch = batch("TEST-A");
        UUID secondBatch = batch("TEST-B");
        String first = token("TEST-A");
        String second = token("TEST-B");
        JsonNode firstSession = redeem(first);
        JsonNode secondSession = redeem(second);
        UUID firstId = UUID.fromString(firstSession.get("evaluationId").asText());
        UUID secondId = UUID.fromString(secondSession.get("evaluationId").asText());
        assertThat(batchFor(firstId)).isEqualTo(firstBatch);
        assertThat(batchFor(secondId)).isEqualTo(secondBatch);
        String hash = jdbc.queryForObject("select token_hash from assessment.evaluation_links where batch_id=?",
                String.class, firstBatch);
        assertThat(hash).matches("[0-9a-f]{64}").isNotEqualTo(first);

        String auth = "Bearer " + firstSession.get("accessToken").asText();
        mvc.perform(get("/evaluations/{id}", firstId).header("Authorization", auth)).andExpect(status().isOk());
        mvc.perform(get("/evaluations/{id}", secondId).header("Authorization", auth)).andExpect(status().isUnauthorized());

        String tampered = (first.charAt(0) == 'A' ? "B" : "A") + first.substring(1);
        redeemRequest(tampered).andExpect(status().isNotFound());
        JsonNode newSession = redeem(token("TEST-A"));
        assertThat(newSession.get("evaluationId")).isEqualTo(firstSession.get("evaluationId"));
        mvc.perform(get("/evaluations/{id}", firstId).header("Authorization", auth)).andExpect(status().isUnauthorized());
        redeemRequest(first).andExpect(status().isGone());

        jdbc.update("update assessment.evaluation_links set expires_at=current_timestamp where batch_id=?", secondBatch);
        redeemRequest(second).andExpect(status().isGone());
    }

    @Test
    void linkCannotReopenACancelledEvaluation() throws Exception {
        UUID batch = batch("TEST-CANCELLED");
        String token = token("TEST-CANCELLED");
        jdbc.update("""
                insert into assessment.evaluation_task_cancellations(id,user_id,batch_id,mentor_id,reason,cancelled_at,cancelled_by)
                values (?,?,?,?,'Nghỉ thực tập',current_timestamp,?)
                """, UUID.randomUUID(), USER, batch, MENTOR, MENTOR);
        redeemRequest(token).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("EVALUATION_CANCELLED"));
        assertThat(jdbc.queryForObject("select count(*) from assessment.evaluations where batch_id=?", Integer.class, batch)).isZero();
    }

    @Test
    void concurrentRedemptionsAndRegularCreationShareOneDraft() throws Exception {
        UUID batchId = batch("TEST-RACE");
        String token = token("TEST-RACE");
        try (var workers = Executors.newFixedThreadPool(3)) {
            var a = workers.submit(() -> redeem(token).get("evaluationId").asText());
            var b = workers.submit(() -> redeem(token).get("evaluationId").asText());
            var regular = workers.submit(() -> response(mvc.perform(post("/evaluations")
                    .header("Authorization", "Bearer " + jwt.generateJwtToken(MENTOR, Role.MENTOR, null))
                    .contentType("application/json").content(json.writeValueAsString(Map.of(
                            "templateId", TEMPLATE, "userId", USER, "batchId", batchId, "context", "INTERNSHIP"))))
                    .andExpect(status().isCreated())).get("id").asText());
            assertThat(a.get()).isEqualTo(b.get()).isEqualTo(regular.get());
        }
        assertThat(jdbc.queryForObject("select count(*) from assessment.evaluations where batch_id=?",
                Integer.class, batchId)).isEqualTo(1);
    }

    @Test
    void regularCreationRequiresTheAssignedMentorCandidateAndBatchTemplate() throws Exception {
        UUID batch = batch("TEST-DIRECT");
        regularCreation(USER, MENTOR, null, TEMPLATE).andExpect(status().isBadRequest());
        regularCreation(USER, OTHER_MENTOR, batch, TEMPLATE).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("EVALUATION_ASSIGNMENT_MISMATCH"));
        regularCreation(UUID.randomUUID(), MENTOR, batch, TEMPLATE).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("EVALUATION_IDENTITY_NOT_FOUND"));
        regularCreation(USER, MENTOR, batch, UUID.randomUUID()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EVALUATION_TEMPLATE_MISMATCH"));
        String id = response(regularCreation(USER, MENTOR, batch, TEMPLATE).andExpect(status().isCreated()))
                .path("id").asText();
        assertThat(redeem(token("TEST-DIRECT")).path("evaluationId").asText()).isEqualTo(id);
    }

    private ResultActions regularCreation(UUID candidate, UUID mentor, UUID batch, UUID template) throws Exception {
        var body = json.createObjectNode().put("userId", candidate.toString())
                .put("templateId", template.toString()).put("context", "INTERNSHIP");
        if (batch != null) body.put("batchId", batch.toString());
        return mvc.perform(post("/evaluations")
                .header("Authorization", "Bearer " + jwt.generateJwtToken(mentor, Role.MENTOR, null))
                .contentType("application/json").content(json.writeValueAsString(body)));
    }

    @Test
    void submittedSessionReopensSameEvaluationAndCannotWrite() throws Exception {
        batch("TEST-SUBMITTED");
        String token = token("TEST-SUBMITTED");
        JsonNode session = redeem(token);
        String id = session.get("evaluationId").asText();
        jdbc.update("update assessment.evaluations set status='SUBMITTED' where id=?", UUID.fromString(id));
        redeemRequest(token).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SUBMITTED"));
        mvc.perform(put("/evaluations/{id}", id).header("Authorization", "Bearer " + session.get("accessToken").asText())
                .contentType("application/json").content("{\"scores\":[]}")).andExpect(status().isConflict());
    }

    @Test
    void scopedSubmitRollsBackWhenProfileIsUnavailableThenRetriesThroughInternalRoute() throws Exception {
        batch("TEST-EVIDENCE");
        String token = token("TEST-EVIDENCE");
        JsonNode session = redeem(token);
        String id = session.get("evaluationId").asText();
        String auth = "Bearer " + session.get("accessToken").asText();
        var scores = java.util.stream.IntStream.rangeClosed(1, 5)
                .mapToObj(index -> Map.of("criterionId", "b1000000-0000-0000-0000-00000000000" + index, "score", 85))
                .toList();
        mvc.perform(put("/evaluations/{id}", id).header("Authorization", auth).contentType("application/json")
                .content(json.writeValueAsString(Map.of("scores", scores)))).andExpect(status().isOk());
        PROFILE_ATTEMPTS.set(0);
        mvc.perform(post("/evaluations/{id}/submit", id).header("Authorization", auth))
                .andExpect(status().isServiceUnavailable());
        redeemRequest(token).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DRAFT"));
        mvc.perform(post("/evaluations/{id}/submit", id).header("Authorization", auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SUBMITTED"));
        assertThat(PROFILE_ATTEMPTS.get()).isEqualTo(2);
    }

    private UUID batch(String code) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into assessment.internship_batch_links (evaluation_batch_id, pm_batch_id, template_id) values (?,?,?)",
                id, code, TEMPLATE);
        return id;
    }

    private UUID batchFor(UUID id) {
        return jdbc.queryForObject("select batch_id from assessment.evaluations where id=?", UUID.class, id);
    }

    private String token(String batch) throws Exception {
        return response(issue(batch, "mentor@example.test", "pm-test-key").andExpect(status().isOk()))
                .get("url").asText().substring("https://jobs.example.test/evaluate/".length());
    }

    private ResultActions issue(String batch, String email, String key) throws Exception {
        var request = post(CREATE).contentType("application/json").content(json.writeValueAsString(
                Map.of("mentorEmail", email, "lmsUserId", "lms-sv-tt04", "batchId", batch)));
        if (key != null) {
            request.header("X-Service-Key", key);
        }
        return mvc.perform(request);
    }

    private JsonNode redeem(String token) throws Exception {
        return response(redeemRequest(token).andExpect(status().isOk()));
    }

    private ResultActions redeemRequest(String token) throws Exception {
        return mvc.perform(post(REDEEM).contentType("application/json")
                .content(json.writeValueAsString(Map.of("token", token))));
    }

    private JsonNode response(ResultActions actions) throws Exception {
        return json.readTree(actions.andReturn().getResponse().getContentAsString());
    }

    private static HttpServer upstream() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/pm/students/lms-sv-tt04/internships", exchange -> send(exchange,
                    java.util.List.of("TEST-A", "TEST-B", "TEST-RACE", "TEST-SUBMITTED", "TEST-EVIDENCE",
                                    "TEST-UNASSIGNED", "TEST-DIRECT", "TEST-CANCELLED").stream()
                            .map(batch -> Map.of("batchId", batch, "mentorEmail", "mentor@example.test")).toList()));
            server.createContext("/internal/evaluation-identities/candidate", exchange -> send(exchange, Map.of("userId", USER)));
            server.createContext("/internal/users/" + USER, exchange -> send(exchange, Map.of("fullName", "Thực tập sinh TT-04")));
            server.createContext("/internal/users/" + USER + "/lms-identity",
                    exchange -> send(exchange, Map.of("userId", USER, "lmsUserId", "lms-sv-tt04")));
            server.createContext("/internal/evaluation-identities/mentor", exchange -> send(exchange, Map.of("mentorId", MENTOR)));
            server.createContext("/internal/evaluation-identities/mentor/" + MENTOR,
                    exchange -> send(exchange, Map.of("email", "mentor@example.test")));
            server.createContext("/internal/evaluation-identities/mentor/" + OTHER_MENTOR,
                    exchange -> send(exchange, Map.of("email", "other@example.test")));
            server.createContext("/internal/evaluation-identities/session", exchange -> {
                JsonNode body = new ObjectMapper().readTree(exchange.getRequestBody());
                Instant now = Instant.now();
                Instant expiresAt = now.plusSeconds(3600);
                String token = new EvaluationSessionJwt(SECRET).issue(new EvaluationSessionJwt.Session(
                        MENTOR, UUID.fromString(body.get("evaluationId").asText()),
                        UUID.fromString(body.get("linkId").asText()), expiresAt), now);
                send(exchange, Map.of("accessToken", token, "expiresAt", expiresAt.toString()));
            });
            server.createContext("/internal/profiles/" + USER + "/mentor-skills", exchange -> {
                try (exchange) {
                    exchange.sendResponseHeaders(401, -1);
                }
            });
            server.createContext("/internal/profiles/" + USER + "/assessment-mentor-skills", exchange -> {
                try (exchange) {
                    if (!"dev-internal-key".equals(exchange.getRequestHeaders().getFirst("X-Internal-Key"))
                            || exchange.getRequestHeaders().containsKey("Authorization")) {
                        exchange.sendResponseHeaders(401, -1);
                        return;
                    }
                    exchange.sendResponseHeaders(PROFILE_ATTEMPTS.incrementAndGet() == 1 ? 503 : 204, -1);
                }
            });
            server.start();
            return server;
        } catch (java.io.IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static void send(HttpExchange exchange, Object value) throws java.io.IOException {
        try (exchange) {
            byte[] body = new ObjectMapper().writeValueAsString(value).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
        }
    }
}
