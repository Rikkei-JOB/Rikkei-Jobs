package com.rikkei.jobs.gateway;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.*;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT, properties="logging.level.root=WARN")
class LearningRouteIntegrationTest {
    private record Received(String method, String path, String query, String authorization, String body) {}
    private static final AtomicReference<Received> received = new AtomicReference<>();
    private static final HttpServer learning = stub();
    @LocalServerPort int port;
    @DynamicPropertySource static void address(DynamicPropertyRegistry registry) {
        registry.add("LEARNING_SERVICE_URL", () -> "http://localhost:" + learning.getAddress().getPort());
    }
    @BeforeEach void reset() { received.set(null); }
    @AfterAll static void stop() { learning.stop(0); }

    private HttpResponse<String> get(String pathAndQuery) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + pathAndQuery))
            .timeout(Duration.ofSeconds(10)).header("Authorization", "Bearer candidate-token").GET().build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String pathAndQuery, String body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + pathAndQuery))
            .timeout(Duration.ofSeconds(10)).header("Authorization", "Bearer candidate-token").header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }

    @Test void routesTargetPositionsMeTargetAndGapAnalysis() throws Exception {
        assertThat(get("/api/v1/target-positions").statusCode()).isEqualTo(200);
        assertThat(received.get()).isEqualTo(new Received("GET", "/target-positions", null, "Bearer candidate-token", ""));
        assertThat(get("/api/v1/me/target").statusCode()).isEqualTo(200);
        assertThat(received.get()).isEqualTo(new Received("GET", "/me/target", null, "Bearer candidate-token", ""));
        assertThat(get("/api/v1/me/gap-analysis?jobId=abc").statusCode()).isEqualTo(200);
        assertThat(received.get()).isEqualTo(new Received("GET", "/me/gap-analysis", "jobId=abc", "Bearer candidate-token", ""));
    }
    @Test void routesCourseSuggestionsAndForwardsToken() throws Exception {
        assertThat(get("/api/v1/me/course-suggestions").statusCode()).isEqualTo(200);
        assertThat(received.get()).isEqualTo(new Received("GET", "/me/course-suggestions", null, "Bearer candidate-token", ""));
    }
    @Test void routesEnrollmentsAndForwardsToken() throws Exception {
        String body = "{\"lmsCourseId\":\"LMS-C-SPRING-01\",\"skillId\":\"s-1\"}";
        assertThat(post("/api/v1/me/enrollments", body).statusCode()).isEqualTo(200);
        assertThat(received.get()).isEqualTo(new Received("POST", "/me/enrollments", null, "Bearer candidate-token", body));
        assertThat(get("/api/v1/me/enrollments").statusCode()).isEqualTo(200);
        assertThat(received.get()).isEqualTo(new Received("GET", "/me/enrollments", null, "Bearer candidate-token", ""));
    }
    @Test void routesEnrollmentsSubpathRefresh() throws Exception {
        assertThat(post("/api/v1/me/enrollments/refresh", "").statusCode()).isEqualTo(200);
        assertThat(received.get().path()).isEqualTo("/me/enrollments/refresh");
    }
    @Test void routesLearningPathPostAndForwardsToken() throws Exception {
        assertThat(post("/api/v1/me/learning-path", "").statusCode()).isEqualTo(200);
        assertThat(received.get()).isEqualTo(new Received("POST", "/me/learning-path", null, "Bearer candidate-token", ""));
        assertThat(get("/api/v1/me/learning-path/history").statusCode()).isEqualTo(200);
        assertThat(received.get().path()).isEqualTo("/me/learning-path/history");
    }
    @Test void forwardsPutBodyOfMeTarget() throws Exception {
        String body = "{\"positionId\":\"p-1\"}";
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/me/target"))
            .timeout(Duration.ofSeconds(10)).header("Authorization", "Bearer candidate-token").header("Content-Type", "application/json")
            .PUT(HttpRequest.BodyPublishers.ofString(body)).build();
        var response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(received.get()).isEqualTo(new Received("PUT", "/me/target", null, "Bearer candidate-token", body));
    }
    @Test void routesStaffUpskillingAndSubpaths() throws Exception {
        assertThat(get("/api/v1/staff/upskilling").statusCode()).isEqualTo(200);
        assertThat(received.get()).isEqualTo(new Received("GET", "/staff/upskilling", null, "Bearer candidate-token", ""));
        assertThat(get("/api/v1/staff/upskilling/summary").statusCode()).isEqualTo(200);
        assertThat(received.get()).isEqualTo(new Received("GET", "/staff/upskilling/summary", null, "Bearer candidate-token", ""));
        assertThat(get("/api/v1/staff/upskilling/export").statusCode()).isEqualTo(200);
        assertThat(received.get().path()).isEqualTo("/staff/upskilling/export");
        String id = "3f2b8c1e-5a4d-4e6f-9b7a-1c2d3e4f5a6b";
        assertThat(get("/api/v1/staff/upskilling/" + id + "/learning-path").statusCode()).isEqualTo(200);
        assertThat(received.get().path()).isEqualTo("/staff/upskilling/" + id + "/learning-path");
    }
    @Test void learningPrefixStillRouted() throws Exception {
        assertThat(get("/api/v1/learning/ping").statusCode()).isEqualTo(200);
        assertThat(received.get().path()).isEqualTo("/learning/ping");
    }
    // Đường na ná không được chuyển tiếp: gateway tự trả 404 và stub không nhận request nào.
    @Test void lookalikePathsAreNotForwarded() throws Exception {
        for (String path : new String[]{"/api/v1/me/targets", "/api/v1/target-positions-x", "/api/v1/me/course-suggestion", "/api/v1/me/course-suggestions-x", "/api/v1/me/enrollment", "/api/v1/me/enrollments-x", "/api/v1/me/learning-paths", "/api/v1/me/learning-path-x", "/api/v1/staff/upskillings", "/api/v1/staff/upskilling-x"}) {
            assertThat(get(path).statusCode()).isEqualTo(404);
            assertThat(received.get()).isNull();
        }
    }
    private static HttpServer stub() {
        try {
            var server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/", exchange -> {
                received.set(new Received(exchange.getRequestMethod(), exchange.getRequestURI().getRawPath(), exchange.getRequestURI().getRawQuery(),
                    exchange.getRequestHeaders().getFirst("Authorization"), new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
                byte[] body = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                try (var output = exchange.getResponseBody()) { output.write(body); }
            });
            server.start(); return server;
        } catch (IOException error) { throw new ExceptionInInitializerError(error); }
    }
}
