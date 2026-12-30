package com.rikkei.jobs.gateway;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"logging.level.root=WARN", "debug=false"})
class AssessmentRouteIntegrationTest {
    private static final AtomicReference<String> ASSESSMENT_HIT = new AtomicReference<>();
    private static final AtomicReference<String> PROFILE_HIT = new AtomicReference<>();
    private static final AtomicReference<String> LEARNING_HIT = new AtomicReference<>();
    private static final AtomicReference<String> AUTH = new AtomicReference<>();
    private static final HttpServer ASSESSMENT = stub(ASSESSMENT_HIT);
    private static final HttpServer PROFILE = stub(PROFILE_HIT);
    private static final HttpServer LEARNING = stub(LEARNING_HIT);
    private static final String ID = "11111111-1111-1111-1111-111111111111";

    @LocalServerPort int port;

    @DynamicPropertySource
    static void addresses(DynamicPropertyRegistry registry) {
        registry.add("ASSESSMENT_SERVICE_URL", () -> "http://localhost:" + ASSESSMENT.getAddress().getPort());
        registry.add("PROFILE_SERVICE_URL", () -> "http://localhost:" + PROFILE.getAddress().getPort());
        registry.add("LEARNING_SERVICE_URL", () -> "http://localhost:" + LEARNING.getAddress().getPort());
    }

    @AfterAll
    static void stop() {
        ASSESSMENT.stop(0);
        PROFILE.stop(0);
        LEARNING.stop(0);
    }

    @ParameterizedTest
    @CsvSource({
            "evaluation-templates,assessment",
            "admin/evaluation-templates,assessment",
            "admin/evaluation-templates/" + ID + ",assessment",
            "evaluations/" + ID + ",assessment",
            "mentor/evaluation-tasks,assessment",
            "mentor/evaluation-tasks/cancel,assessment",
            "profiles/" + ID + "/evaluations,assessment",
            "profiles/" + ID + "/skills,profile",
            "me/self-assessment/template,assessment",
            "me/self-assessments,assessment",
            "me/skill-comparison,assessment",
            "me/target,learning",
            "me/gap-analysis,learning",
            "me/data-reports,profile"})
    void forwardsToExpectedBackend(String path, String backend) throws Exception {
        ASSESSMENT_HIT.set(null);
        PROFILE_HIT.set(null);
        LEARNING_HIT.set(null);
        AUTH.set(null);
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/" + path))
                .header("Authorization", "Bearer t").timeout(Duration.ofSeconds(10)).GET().build();
        HttpResponse<String> response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(200);
        // Đúng một backend nhận đường dẫn (sau StripPrefix), các backend còn lại không nhận gì.
        Map<String, AtomicReference<String>> hits = Map.of(
                "assessment", ASSESSMENT_HIT, "profile", PROFILE_HIT, "learning", LEARNING_HIT);
        hits.forEach((name, hit) -> {
            if (name.equals(backend)) {
                assertThat(hit.get()).isEqualTo("/" + path);
            } else {
                assertThat(hit.get()).isNull();
            }
        });
        assertThat(AUTH.get()).isEqualTo("Bearer t");
    }

    private static HttpServer stub(AtomicReference<String> hit) {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/", exchange -> {
                hit.set(exchange.getRequestURI().getRawPath());
                AUTH.set(exchange.getRequestHeaders().getFirst("Authorization"));
                byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                try (var output = exchange.getResponseBody()) {
                    output.write(body);
                }
            });
            server.start();
            return server;
        } catch (IOException error) {
            throw new ExceptionInInitializerError(error);
        }
    }
}
