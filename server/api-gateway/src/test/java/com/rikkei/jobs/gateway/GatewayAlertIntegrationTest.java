package com.rikkei.jobs.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * NT-09: gateway báo khi service phía sau không trả lời (không có service nào tự báo được),
 * nhưng không báo lại lỗi 500 mà service đã trả (service đó tự báo).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"logging.level.root=WARN", "alert.environment=test"})
class GatewayAlertIntegrationTest {

    static final List<String> ALERTS = new CopyOnWriteArrayList<>();
    /** Webhook giả và một "company-service" luôn trả 500. */
    static final HttpServer STUB = stub();
    /** Cổng không có ai nghe: "learning-service" đã sập. */
    static final int DEAD_PORT = freePort();

    @LocalServerPort int port;

    @DynamicPropertySource
    static void addresses(DynamicPropertyRegistry registry) {
        String base = "http://127.0.0.1:" + STUB.getAddress().getPort();
        registry.add("alert.discord-webhook-url", () -> base + "/discord");
        registry.add("COMPANY_SERVICE_URL", () -> base);
        registry.add("LEARNING_SERVICE_URL", () -> "http://127.0.0.1:" + DEAD_PORT);
    }

    @AfterAll
    static void stop() {
        STUB.stop(0);
    }

    @BeforeEach
    void reset() {
        ALERTS.clear();
    }

    private int get(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .timeout(Duration.ofSeconds(15)).GET().build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    @Test
    void downstreamDownIsReportedByGateway() throws Exception {
        int status = get("/api/v1/learning/ping");

        assertThat(status).isGreaterThanOrEqualTo(500);
        awaitAlerts(1);
        assertThat(ALERTS).hasSize(1);
        assertThat(ALERTS.get(0))
                .contains("ở api-gateway (test)")
                .contains("GET /api/v1/learning/ping")
                .contains("Thời điểm: ");
    }

    @Test
    void errorReturnedByServiceIsLeftToTheService() throws Exception {
        assertThat(get("/api/v1/company/boom")).isEqualTo(500);

        Thread.sleep(500);
        assertThat(ALERTS).isEmpty();
    }

    private static void awaitAlerts(int count) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (ALERTS.size() < count && System.nanoTime() < deadline) {
            Thread.sleep(20);
        }
    }

    private static HttpServer stub() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/discord", exchange -> {
                ALERTS.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                exchange.sendResponseHeaders(204, -1);
                exchange.close();
            });
            server.createContext("/company", exchange -> {
                byte[] body = "{\"code\":\"INTERNAL_ERROR\"}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(500, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
