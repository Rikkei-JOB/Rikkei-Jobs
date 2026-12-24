package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rikkei.jobs.learning.client.HttpProfileSkillClient;
import com.rikkei.jobs.learning.config.AppProperties;
import com.rikkei.jobs.learning.exception.LearningErrorCode;
import com.rikkei.jobs.learning.exception.LearningException;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class HttpProfileSkillClientTest {

    private static final String MESSAGE =
            "Không lấy được điểm kỹ năng của ứng viên, vui lòng thử lại.";

    private HttpServer server;
    private final AtomicInteger calls = new AtomicInteger();
    private final AtomicReference<String> method = new AtomicReference<>();
    private final AtomicReference<String> path = new AtomicReference<>();
    private final AtomicReference<String> internalKey = new AtomicReference<>();
    private final AtomicReference<String> authorization = new AtomicReference<>();

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    private HttpProfileSkillClient startServer(
            int status, String body, String serviceKey, long delayMs, Duration timeout)
            throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            calls.incrementAndGet();
            method.set(exchange.getRequestMethod());
            path.set(exchange.getRequestURI().getPath());
            internalKey.set(exchange.getRequestHeaders().getFirst("X-Internal-Key"));
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            try {
                if (delayMs > 0) {
                    Thread.sleep(delayMs);
                }
                byte[] bytes = body == null ? new byte[0] : body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                if (bytes.length == 0) {
                    exchange.sendResponseHeaders(status, -1);
                } else {
                    exchange.sendResponseHeaders(status, bytes.length);
                    exchange.getResponseBody().write(bytes);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (IOException ignored) {
                // Client đã ngắt kết nối do timeout trước khi server kịp ghi phản hồi.
            } finally {
                exchange.close();
            }
        });
        server.start();

        AppProperties props = new AppProperties();
        props.getProfile().setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
        props.getInternal().setServiceKey(serviceKey);
        return timeout == null
                ? new HttpProfileSkillClient(props)
                : new HttpProfileSkillClient(props, timeout);
    }

    private HttpProfileSkillClient startServer(int status, String body, String serviceKey)
            throws IOException {
        return startServer(status, body, serviceKey, 0L, null);
    }

    private static void assertUnavailable(Throwable throwable) {
        assertThat(throwable).isInstanceOfSatisfying(LearningException.class, ex -> {
            assertThat(ex.getCode()).isEqualTo(LearningErrorCode.EXTERNAL_UNAVAILABLE);
            assertThat(ex.getMessage()).isEqualTo(MESSAGE);
        });
    }

    @Test
    void sendsInternalKeyAndForwardsAuthorizationAndParsesScores() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID javaSkill = UUID.randomUUID();
        UUID gitSkill = UUID.randomUUID();
        String body = "["
                + "{\"skillId\":\"" + javaSkill + "\",\"verifiedScore\":82.06,\"updatedAt\":\"2026-11-01T10:00:00Z\"},"
                + "{\"skillId\":\"" + gitSkill + "\",\"verifiedScore\":90,\"updatedAt\":\"2026-11-02T10:00:00Z\"}"
                + "]";
        HttpProfileSkillClient client = startServer(200, body, "internal-secret-key");

        Map<UUID, BigDecimal> scores = client.verifiedScores(userId, "Bearer abc.def");

        assertThat(calls.get()).isEqualTo(1);
        assertThat(method.get()).isEqualTo("GET");
        assertThat(path.get()).isEqualTo("/internal/profiles/" + userId + "/verified-skills");
        assertThat(internalKey.get()).isEqualTo("internal-secret-key");
        assertThat(authorization.get()).isEqualTo("Bearer abc.def");
        assertThat(scores).containsOnlyKeys(javaSkill, gitSkill);
        assertThat(scores.get(javaSkill).compareTo(new BigDecimal("82.06"))).isZero();
        assertThat(scores.get(gitSkill).compareTo(new BigDecimal("90"))).isZero();
    }

    @Test
    void emptyArrayReturnsEmptyMap() throws Exception {
        HttpProfileSkillClient client = startServer(200, "[]", "internal-secret-key");

        Map<UUID, BigDecimal> scores = client.verifiedScores(UUID.randomUUID(), "Bearer abc.def");

        assertThat(scores).isEmpty();
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void serverErrorIsUnavailable() throws Exception {
        HttpProfileSkillClient client = startServer(500, "{\"code\":\"INTERNAL_ERROR\"}", "internal-secret-key");

        assertThatThrownBy(() -> client.verifiedScores(UUID.randomUUID(), "Bearer abc.def"))
                .satisfies(HttpProfileSkillClientTest::assertUnavailable);
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void notFoundIsUnavailable() throws Exception {
        HttpProfileSkillClient client = startServer(404, "{\"code\":\"NOT_FOUND\"}", "internal-secret-key");

        assertThatThrownBy(() -> client.verifiedScores(UUID.randomUUID(), "Bearer abc.def"))
                .satisfies(HttpProfileSkillClientTest::assertUnavailable);
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void unauthorizedIsUnavailable() throws Exception {
        String secretKey = "super-secret-internal-key";
        String token = "Bearer abc.def";
        HttpProfileSkillClient client = startServer(401, "{\"code\":\"INVALID_SERVICE_KEY\"}", secretKey);

        assertThatThrownBy(() -> client.verifiedScores(UUID.randomUUID(), token))
                .satisfies(HttpProfileSkillClientTest::assertUnavailable)
                .satisfies(ex -> {
                    assertThat(ex.getMessage()).doesNotContain(secretKey);
                    assertThat(ex.getMessage()).doesNotContain(token);
                });
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void bodyNotArrayIsUnavailable() throws Exception {
        HttpProfileSkillClient client = startServer(200, "{\"items\":[]}", "internal-secret-key");

        assertThatThrownBy(() -> client.verifiedScores(UUID.randomUUID(), "Bearer abc.def"))
                .satisfies(HttpProfileSkillClientTest::assertUnavailable);

        server.stop(0);
        HttpProfileSkillClient nullBodyClient = startServer(200, "", "internal-secret-key");

        assertThatThrownBy(() -> nullBodyClient.verifiedScores(UUID.randomUUID(), "Bearer abc.def"))
                .satisfies(HttpProfileSkillClientTest::assertUnavailable);
    }

    @Test
    void scoreNotNumberIsUnavailable() throws Exception {
        UUID validSkill = UUID.randomUUID();
        UUID badSkill = UUID.randomUUID();
        String stringScoreBody = "["
                + "{\"skillId\":\"" + validSkill + "\",\"verifiedScore\":82.06,\"updatedAt\":\"2026-11-01T10:00:00Z\"},"
                + "{\"skillId\":\"" + badSkill + "\",\"verifiedScore\":\"82.06\",\"updatedAt\":\"2026-11-01T10:00:00Z\"}"
                + "]";
        HttpProfileSkillClient client = startServer(200, stringScoreBody, "internal-secret-key");

        assertThatThrownBy(() -> client.verifiedScores(UUID.randomUUID(), "Bearer abc.def"))
                .satisfies(HttpProfileSkillClientTest::assertUnavailable);

        server.stop(0);
        String nullScoreBody = "["
                + "{\"skillId\":\"" + validSkill + "\",\"verifiedScore\":null,\"updatedAt\":\"2026-11-01T10:00:00Z\"}"
                + "]";
        HttpProfileSkillClient nullScoreClient = startServer(200, nullScoreBody, "internal-secret-key");

        assertThatThrownBy(() -> nullScoreClient.verifiedScores(UUID.randomUUID(), "Bearer abc.def"))
                .satisfies(HttpProfileSkillClientTest::assertUnavailable);
    }

    @Test
    void skillIdNotUuidIsUnavailable() throws Exception {
        UUID validSkill = UUID.randomUUID();
        String body = "["
                + "{\"skillId\":\"" + validSkill + "\",\"verifiedScore\":82.06,\"updatedAt\":\"2026-11-01T10:00:00Z\"},"
                + "{\"skillId\":\"not-a-uuid\",\"verifiedScore\":90,\"updatedAt\":\"2026-11-01T10:00:00Z\"}"
                + "]";
        HttpProfileSkillClient client = startServer(200, body, "internal-secret-key");

        assertThatThrownBy(() -> client.verifiedScores(UUID.randomUUID(), "Bearer abc.def"))
                .satisfies(HttpProfileSkillClientTest::assertUnavailable);
    }

    @Test
    void blankServiceKeyIsUnavailableAndSendsNoRequest() throws Exception {
        String blankKey = "   \t  ";
        HttpProfileSkillClient blankKeyClient = startServer(200, "[]", blankKey);

        assertThatThrownBy(() -> blankKeyClient.verifiedScores(UUID.randomUUID(), "Bearer abc.def"))
                .satisfies(HttpProfileSkillClientTest::assertUnavailable)
                .satisfies(ex -> assertThat(ex.getMessage()).doesNotContain(blankKey));
        assertThat(calls.get()).isZero();

        server.stop(0);
        HttpProfileSkillClient nullKeyClient = startServer(200, "[]", null);

        assertThatThrownBy(() -> nullKeyClient.verifiedScores(UUID.randomUUID(), "Bearer abc.def"))
                .satisfies(HttpProfileSkillClientTest::assertUnavailable);
        assertThat(calls.get()).isZero();
    }

    @Test
    void blankAuthorizationIsUnavailableAndSendsNoRequest() throws Exception {
        HttpProfileSkillClient client = startServer(200, "[]", "internal-secret-key");

        assertThatThrownBy(() -> client.verifiedScores(UUID.randomUUID(), "   "))
                .satisfies(HttpProfileSkillClientTest::assertUnavailable);
        assertThatThrownBy(() -> client.verifiedScores(UUID.randomUUID(), null))
                .satisfies(HttpProfileSkillClientTest::assertUnavailable);
        assertThat(calls.get()).isZero();
    }

    @Test
    void timeoutIsUnavailable() throws Exception {
        HttpProfileSkillClient client =
                startServer(200, "[]", "internal-secret-key", 1500L, Duration.ofMillis(300));

        long startedAt = System.nanoTime();
        assertThatThrownBy(() -> client.verifiedScores(UUID.randomUUID(), "Bearer abc.def"))
                .satisfies(HttpProfileSkillClientTest::assertUnavailable);
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);

        assertThat(elapsedMs).isLessThan(1200L);
        assertThat(calls.get()).isEqualTo(1);
    }
}
