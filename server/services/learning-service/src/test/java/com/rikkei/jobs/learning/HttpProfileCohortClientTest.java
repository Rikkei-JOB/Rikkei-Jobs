package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rikkei.jobs.learning.client.CohortInfo;
import com.rikkei.jobs.learning.client.HttpProfileCohortClient;
import com.rikkei.jobs.learning.config.AppProperties;
import com.rikkei.jobs.learning.exception.LearningErrorCode;
import com.rikkei.jobs.learning.exception.LearningException;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class HttpProfileCohortClientTest {

    private static final String KEY = "internal-secret-key";
    private static final String OK_BODY =
            "{\"fullName\":\"Nguyễn Văn A\",\"classCode\":\"JV01\",\"courseName\":\"Java cơ bản\"}";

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

    private HttpProfileCohortClient startServer(int status, String body, String serviceKey) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            calls.incrementAndGet();
            method.set(exchange.getRequestMethod());
            path.set(exchange.getRequestURI().getPath());
            internalKey.set(exchange.getRequestHeaders().getFirst("X-Internal-Key"));
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            try {
                byte[] bytes = body == null ? new byte[0] : body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                if (bytes.length == 0) {
                    exchange.sendResponseHeaders(status, -1);
                } else {
                    exchange.sendResponseHeaders(status, bytes.length);
                    exchange.getResponseBody().write(bytes);
                }
            } catch (IOException ignored) {
                // Client đã ngắt kết nối.
            } finally {
                exchange.close();
            }
        });
        server.start();

        AppProperties props = new AppProperties();
        props.getProfile().setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
        props.getInternal().setServiceKey(serviceKey);
        return new HttpProfileCohortClient(props);
    }

    private static void assertUnavailable(Throwable throwable) {
        assertThat(throwable).isInstanceOfSatisfying(LearningException.class,
                ex -> assertThat(ex.getCode()).isEqualTo(LearningErrorCode.EXTERNAL_UNAVAILABLE));
    }

    @Test
    void returnsCohortOnSuccess() throws Exception {
        HttpProfileCohortClient client = startServer(200, OK_BODY, KEY);

        Optional<CohortInfo> result = client.find(UUID.randomUUID());

        assertThat(result).contains(new CohortInfo("Nguyễn Văn A", "JV01", "Java cơ bản"));
    }

    @Test
    void sendsInternalKeyHeader() throws Exception {
        UUID userId = UUID.randomUUID();
        HttpProfileCohortClient client = startServer(200, OK_BODY, KEY);

        client.find(userId);

        assertThat(calls.get()).isEqualTo(1);
        assertThat(method.get()).isEqualTo("GET");
        assertThat(path.get()).isEqualTo("/internal/profiles/" + userId + "/cohort");
        assertThat(internalKey.get()).isEqualTo(KEY);
        assertThat(authorization.get()).isNull();
    }

    @Test
    void returnsEmptyOn404() throws Exception {
        HttpProfileCohortClient client = startServer(404, "{\"code\":\"NOT_FOUND\"}", KEY);

        assertThat(client.find(UUID.randomUUID())).isEmpty();
    }

    @Test
    void throwsUnavailableOn401() throws Exception {
        HttpProfileCohortClient client = startServer(401, "{\"code\":\"UNAUTHORIZED\"}", KEY);

        assertThatThrownBy(() -> client.find(UUID.randomUUID()))
                .satisfies(HttpProfileCohortClientTest::assertUnavailable);
    }

    @Test
    void throwsUnavailableOnServerError() throws Exception {
        HttpProfileCohortClient client = startServer(500, "{\"code\":\"INTERNAL_ERROR\"}", KEY);

        assertThatThrownBy(() -> client.find(UUID.randomUUID()))
                .satisfies(HttpProfileCohortClientTest::assertUnavailable);
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void throwsUnavailableOnMalformedBody() throws Exception {
        String[] bodies = {
            "",
            "[]",
            "\"abc\"",
            "{\"classCode\":\"JV01\",\"courseName\":\"Java\"}",
            "{\"fullName\":\"A\",\"courseName\":\"Java\"}",
            "{\"fullName\":\"A\",\"classCode\":\"JV01\"}",
            "{\"fullName\":1,\"classCode\":\"JV01\",\"courseName\":\"Java\"}",
            "{\"fullName\":\"A\",\"classCode\":null,\"courseName\":\"Java\"}"
        };
        for (String body : bodies) {
            HttpProfileCohortClient client = startServer(200, body, KEY);
            assertThatThrownBy(() -> client.find(UUID.randomUUID()))
                    .as("body: %s", body)
                    .satisfies(HttpProfileCohortClientTest::assertUnavailable);
            server.stop(0);
        }
    }

    @Test
    void throwsUnavailableWhenKeyBlank() throws Exception {
        HttpProfileCohortClient client = startServer(200, OK_BODY, " ");

        assertThatThrownBy(() -> client.find(UUID.randomUUID()))
                .satisfies(HttpProfileCohortClientTest::assertUnavailable);
        assertThat(calls.get()).isZero();
    }
}
