package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.learning.client.HttpLmsIdentityClient;
import com.rikkei.jobs.learning.config.AppProperties;
import com.rikkei.jobs.learning.exception.LearningErrorCode;
import com.rikkei.jobs.learning.exception.LearningException;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class HttpLmsIdentityClientTest {

    private static final String KEY = "internal-secret-key";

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

    private HttpLmsIdentityClient startServer(
            int status, String body, String serviceKey, long delayMs, Duration timeout, boolean blankBaseUrl)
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
        props.getIdentity().setBaseUrl(
                blankBaseUrl ? "" : "http://127.0.0.1:" + server.getAddress().getPort());
        props.getInternal().setServiceKey(serviceKey);
        return timeout == null
                ? new HttpLmsIdentityClient(props)
                : new HttpLmsIdentityClient(props, timeout);
    }

    private HttpLmsIdentityClient startServer(int status, String body) throws IOException {
        return startServer(status, body, KEY, 0L, null, false);
    }

    private static String ok(UUID userId, String lmsUserId) {
        return "{\"userId\":\"" + userId + "\",\"lmsUserId\":\"" + lmsUserId + "\"}";
    }

    private static void assertUnavailable(Throwable throwable) {
        assertThat(throwable).isInstanceOfSatisfying(LearningException.class,
                ex -> assertThat(ex.getCode()).isEqualTo(LearningErrorCode.EXTERNAL_UNAVAILABLE));
    }

    @Test
    void successSendsInternalKeyOnly() throws Exception {
        UUID userId = UUID.randomUUID();
        HttpLmsIdentityClient client = startServer(200, ok(userId, "lms-sv-001"));

        assertThat(client.lmsUserId(userId)).isEqualTo("lms-sv-001");

        assertThat(calls.get()).isEqualTo(1);
        assertThat(method.get()).isEqualTo("GET");
        assertThat(path.get()).isEqualTo("/internal/users/" + userId + "/lms-identity");
        assertThat(internalKey.get()).isEqualTo(KEY);
        assertThat(authorization.get()).isNull();
    }

    @Test
    void notFoundThrowsResourceNotFound() throws Exception {
        HttpLmsIdentityClient client = startServer(404, "{\"code\":\"NOT_FOUND\"}");

        assertThatThrownBy(() -> client.lmsUserId(UUID.randomUUID()))
                .isInstanceOf(ResourceNotFoundException.class)
                .isNotInstanceOf(LearningException.class)
                .hasMessage("Tài khoản chưa liên kết với LMS");
    }

    @Test
    void unauthorizedAndServerErrorAreUnavailable() throws Exception {
        HttpLmsIdentityClient client401 = startServer(401, "{\"code\":\"INVALID_SERVICE_KEY\"}");
        assertThatThrownBy(() -> client401.lmsUserId(UUID.randomUUID()))
                .satisfies(HttpLmsIdentityClientTest::assertUnavailable);

        server.stop(0);
        HttpLmsIdentityClient client500 = startServer(500, "{\"code\":\"INTERNAL_ERROR\"}");
        assertThatThrownBy(() -> client500.lmsUserId(UUID.randomUUID()))
                .satisfies(HttpLmsIdentityClientTest::assertUnavailable);
    }

    @Test
    void mismatchedUserIdIsUnavailable() throws Exception {
        HttpLmsIdentityClient client = startServer(200, ok(UUID.randomUUID(), "lms-sv-001"));

        assertThatThrownBy(() -> client.lmsUserId(UUID.randomUUID()))
                .satisfies(HttpLmsIdentityClientTest::assertUnavailable);
    }

    @Test
    void invalidBodiesAreUnavailable() throws Exception {
        UUID userId = UUID.randomUUID();
        String[] bodies = {
            "{\"userId\":\"" + userId + "\"}",
            ok(userId, ""),
            ok(userId, "   "),
            ok(userId, "x".repeat(101)),
            "{\"userId\":\"" + userId + "\",\"lmsUserId\":123}",
            "[]",
            "\"abc\"",
            "khong phai json",
            ""
        };
        for (String body : bodies) {
            HttpLmsIdentityClient client = startServer(200, body);
            assertThatThrownBy(() -> client.lmsUserId(userId))
                    .as("body: %s", body)
                    .satisfies(HttpLmsIdentityClientTest::assertUnavailable);
            server.stop(0);
        }
    }

    @Test
    void timeoutIsUnavailable() throws Exception {
        UUID userId = UUID.randomUUID();
        HttpLmsIdentityClient client =
                startServer(200, ok(userId, "lms-sv-001"), KEY, 1500L, Duration.ofMillis(200), false);

        assertThatThrownBy(() -> client.lmsUserId(userId))
                .satisfies(HttpLmsIdentityClientTest::assertUnavailable);
    }

    @Test
    void invalidConfigOrInputSendsNoRequest() throws Exception {
        UUID userId = UUID.randomUUID();
        String body = ok(userId, "lms-sv-001");

        HttpLmsIdentityClient blankKey = startServer(200, body, "  ", 0L, null, false);
        assertThatThrownBy(() -> blankKey.lmsUserId(userId))
                .satisfies(HttpLmsIdentityClientTest::assertUnavailable);
        assertThat(calls.get()).isZero();
        server.stop(0);

        HttpLmsIdentityClient blankBase = startServer(200, body, KEY, 0L, null, true);
        assertThatThrownBy(() -> blankBase.lmsUserId(userId))
                .satisfies(HttpLmsIdentityClientTest::assertUnavailable);
        assertThat(calls.get()).isZero();
        server.stop(0);

        HttpLmsIdentityClient nullUser = startServer(200, body);
        assertThatThrownBy(() -> nullUser.lmsUserId(null))
                .satisfies(HttpLmsIdentityClientTest::assertUnavailable);
        assertThat(calls.get()).isZero();
    }

    @Test
    void doesNotRetryOnServerError() throws Exception {
        HttpLmsIdentityClient client = startServer(500, "{\"code\":\"INTERNAL_ERROR\"}");

        assertThatThrownBy(() -> client.lmsUserId(UUID.randomUUID()))
                .satisfies(HttpLmsIdentityClientTest::assertUnavailable);
        assertThat(calls.get()).isEqualTo(1);
    }
}
