package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.learning.client.CourseEvidence;
import com.rikkei.jobs.learning.client.CourseEvidenceResult;
import com.rikkei.jobs.learning.client.HttpProfileEvidenceClient;
import com.rikkei.jobs.learning.config.AppProperties;
import com.rikkei.jobs.learning.exception.LearningErrorCode;
import com.rikkei.jobs.learning.exception.LearningException;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

class HttpProfileEvidenceClientTest {

    private static final String KEY = "internal-secret-key";
    private static final String REF = "DT02:course-1";

    private HttpServer server;
    private final AtomicInteger calls = new AtomicInteger();
    private final AtomicReference<String> method = new AtomicReference<>();
    private final AtomicReference<String> path = new AtomicReference<>();
    private final AtomicReference<String> internalKey = new AtomicReference<>();
    private final AtomicReference<String> authorization = new AtomicReference<>();
    private final AtomicReference<String> contentType = new AtomicReference<>();
    private final AtomicReference<String> requestBody = new AtomicReference<>();

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    private HttpProfileEvidenceClient startServer(
            int status, String body, String serviceKey, long delayMs, Duration timeout, boolean blankBaseUrl)
            throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            calls.incrementAndGet();
            method.set(exchange.getRequestMethod());
            path.set(exchange.getRequestURI().getPath());
            internalKey.set(exchange.getRequestHeaders().getFirst("X-Internal-Key"));
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            contentType.set(exchange.getRequestHeaders().getFirst("Content-Type"));
            try {
                requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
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
        props.getProfile().setBaseUrl(blankBaseUrl ? "" : "http://127.0.0.1:" + server.getAddress().getPort());
        props.getInternal().setServiceKey(serviceKey);
        props.getLearning().setCourseEvidenceWeight(new BigDecimal("0.7"));
        return timeout == null
                ? new HttpProfileEvidenceClient(props)
                : new HttpProfileEvidenceClient(props, timeout);
    }

    private HttpProfileEvidenceClient startServer(int status, String body) throws IOException {
        return startServer(status, body, KEY, 0L, null, false);
    }

    private static CourseEvidence evidence(String ref, String title, String score) {
        return new CourseEvidence(ref, UUID.randomUUID(), title, new BigDecimal(score),
                Instant.parse("2026-12-01T03:04:05Z"));
    }

    private static String ok(String ref, String verified) {
        return "{\"sourceRef\":\"" + ref + "\",\"verifiedScore\":" + verified + "}";
    }

    private static void assertUnavailable(Throwable throwable) {
        assertThat(throwable).isInstanceOfSatisfying(LearningException.class,
                ex -> assertThat(ex.getCode()).isEqualTo(LearningErrorCode.EXTERNAL_UNAVAILABLE));
    }

    @Test
    void successSendsExpectedRequest() throws Exception {
        UUID userId = UUID.randomUUID();
        CourseEvidence evidence = evidence(REF, "Khoá Java cơ bản", "88.5");
        HttpProfileEvidenceClient client = startServer(200, ok(REF, "80.5"));

        CourseEvidenceResult result = client.write(userId, evidence);

        assertThat(result.sourceRef()).isEqualTo(REF);
        assertThat(result.verifiedScore()).isEqualByComparingTo("80.5");
        assertThat(calls.get()).isEqualTo(1);
        assertThat(method.get()).isEqualTo("POST");
        assertThat(path.get()).isEqualTo("/internal/profiles/" + userId + "/lms-course-evidence");
        assertThat(internalKey.get()).isEqualTo(KEY);
        assertThat(authorization.get()).isNull();
        assertThat(contentType.get()).startsWith("application/json");
        JsonNode sent = new ObjectMapper().readTree(requestBody.get());
        assertThat(sent.size()).isEqualTo(6);
        assertThat(sent.get("sourceRef").textValue()).isEqualTo(REF);
        assertThat(sent.get("skillId").textValue()).isEqualTo(evidence.skillId().toString());
        assertThat(sent.get("title").textValue()).isEqualTo("Khoá Java cơ bản");
        assertThat(sent.get("score").decimalValue()).isEqualByComparingTo("88.5");
        assertThat(sent.get("weight").decimalValue()).isEqualByComparingTo("0.7");
        assertThat(sent.get("recordedAt").textValue()).isEqualTo(evidence.recordedAt().toString());
    }

    @Test
    void nullOrMissingVerifiedScoreMapsToNull() throws Exception {
        HttpProfileEvidenceClient nullClient = startServer(200, ok(REF, "null"));
        assertThat(nullClient.write(UUID.randomUUID(), evidence(REF, "A", "50")).verifiedScore()).isNull();
        server.stop(0);

        HttpProfileEvidenceClient missingClient = startServer(200, "{\"sourceRef\":\"" + REF + "\"}");
        assertThat(missingClient.write(UUID.randomUUID(), evidence(REF, "A", "50")).verifiedScore()).isNull();
    }

    @Test
    void errorStatusesAreUnavailable() throws Exception {
        for (int status : new int[] {400, 401, 404, 500}) {
            HttpProfileEvidenceClient client = startServer(status, "{\"code\":\"X\"}");
            assertThatThrownBy(() -> client.write(UUID.randomUUID(), evidence(REF, "A", "50")))
                    .as("status %d", status)
                    .satisfies(HttpProfileEvidenceClientTest::assertUnavailable);
            server.stop(0);
        }
    }

    @Test
    void invalidResponsesAreUnavailable() throws Exception {
        String[] bodies = {
            ok("DT02:other", "80"),
            ok(REF, "\"80\""),
            "",
            "[]",
            "\"abc\"",
            "{\"verifiedScore\":80}"
        };
        for (String body : bodies) {
            HttpProfileEvidenceClient client = startServer(200, body);
            assertThatThrownBy(() -> client.write(UUID.randomUUID(), evidence(REF, "A", "50")))
                    .as("body: %s", body)
                    .satisfies(HttpProfileEvidenceClientTest::assertUnavailable);
            server.stop(0);
        }
    }

    @Test
    void timeoutIsUnavailable() throws Exception {
        HttpProfileEvidenceClient client =
                startServer(200, ok(REF, "80"), KEY, 1500L, Duration.ofMillis(200), false);

        assertThatThrownBy(() -> client.write(UUID.randomUUID(), evidence(REF, "A", "50")))
                .satisfies(HttpProfileEvidenceClientTest::assertUnavailable);
    }

    @Test
    void invalidInputSendsNoRequest() throws Exception {
        UUID userId = UUID.randomUUID();
        CourseEvidence[] bad = {
            evidence("XX:course-1", "A", "50"),
            evidence(REF, "A", "-0.01"),
            evidence(REF, "A", "100.01"),
            evidence(REF, "   ", "50"),
        };
        HttpProfileEvidenceClient client = startServer(200, ok(REF, "80"));
        for (CourseEvidence e : bad) {
            assertThatThrownBy(() -> client.write(userId, e))
                    .as("evidence %s", e)
                    .satisfies(HttpProfileEvidenceClientTest::assertUnavailable);
        }
        assertThatThrownBy(() -> client.write(null, evidence(REF, "A", "50")))
                .satisfies(HttpProfileEvidenceClientTest::assertUnavailable);
        assertThatThrownBy(() -> client.write(userId, null))
                .satisfies(HttpProfileEvidenceClientTest::assertUnavailable);
        assertThat(calls.get()).isZero();
        server.stop(0);

        HttpProfileEvidenceClient blankKey = startServer(200, ok(REF, "80"), " ", 0L, null, false);
        assertThatThrownBy(() -> blankKey.write(userId, evidence(REF, "A", "50")))
                .satisfies(HttpProfileEvidenceClientTest::assertUnavailable);
        assertThat(calls.get()).isZero();
        server.stop(0);

        HttpProfileEvidenceClient blankBase = startServer(200, ok(REF, "80"), KEY, 0L, null, true);
        assertThatThrownBy(() -> blankBase.write(userId, evidence(REF, "A", "50")))
                .satisfies(HttpProfileEvidenceClientTest::assertUnavailable);
        assertThat(calls.get()).isZero();
    }

    @Test
    void invalidWeightSendsNoRequest() throws Exception {
        for (String weight : new String[] {"0", "-1"}) {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                calls.incrementAndGet();
                exchange.sendResponseHeaders(200, -1);
                exchange.close();
            });
            server.start();
            AppProperties props = new AppProperties();
            props.getProfile().setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
            props.getInternal().setServiceKey(KEY);
            props.getLearning().setCourseEvidenceWeight(new BigDecimal(weight));
            HttpProfileEvidenceClient client = new HttpProfileEvidenceClient(props);

            assertThatThrownBy(() -> client.write(UUID.randomUUID(), evidence(REF, "A", "50")))
                    .as("weight %s", weight)
                    .satisfies(HttpProfileEvidenceClientTest::assertUnavailable);
            assertThat(calls.get()).isZero();
            server.stop(0);
        }
    }

    @Test
    void boundaryScoresAreAccepted() throws Exception {
        HttpProfileEvidenceClient client = startServer(200, ok(REF, "80"));

        assertThat(client.write(UUID.randomUUID(), evidence(REF, "A", "0")).sourceRef()).isEqualTo(REF);
        assertThat(client.write(UUID.randomUUID(), evidence(REF, "A", "100")).sourceRef()).isEqualTo(REF);
        assertThat(calls.get()).isEqualTo(2);
    }

    @Test
    void doesNotRetryOnServerError() throws Exception {
        HttpProfileEvidenceClient client = startServer(500, "{\"code\":\"INTERNAL_ERROR\"}");

        assertThatThrownBy(() -> client.write(UUID.randomUUID(), evidence(REF, "A", "50")))
                .satisfies(HttpProfileEvidenceClientTest::assertUnavailable);
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void serviceKeyIsNeverLogged() throws Exception {
        Logger logger = (Logger) LoggerFactory.getLogger(HttpProfileEvidenceClient.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            HttpProfileEvidenceClient client = startServer(500, "{\"code\":\"INTERNAL_ERROR\"}");
            assertThatThrownBy(() -> client.write(UUID.randomUUID(), evidence(REF, "A", "50")))
                    .satisfies(HttpProfileEvidenceClientTest::assertUnavailable);
            assertThatThrownBy(() -> client.write(UUID.randomUUID(), evidence("XX:1", "A", "50")))
                    .satisfies(HttpProfileEvidenceClientTest::assertUnavailable);

            assertThat(appender.list).isNotEmpty();
            assertThat(appender.list).allSatisfy(event -> {
                assertThat(event.getFormattedMessage()).doesNotContain(KEY);
                assertThat(event.getThrowableProxy()).isNull();
            });
        } finally {
            logger.detachAppender(appender);
        }
    }
}
