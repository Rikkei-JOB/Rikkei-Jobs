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
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/** NT-12: API quản trị, báo dữ liệu sai và cấu hình đánh giá phải tới profile-service. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"logging.level.root=WARN", "debug=false"})
class ProfileAdminRouteIntegrationTest {
    private static final AtomicReference<String> RECEIVED_PATH = new AtomicReference<>();
    private static final AtomicInteger HITS = new AtomicInteger();
    private static final AtomicInteger COMPANY_HITS = new AtomicInteger();
    private static final HttpServer PROFILE = stub(HITS, RECEIVED_PATH);
    private static final HttpServer COMPANY = stub(COMPANY_HITS, new AtomicReference<>());
    private static final AtomicInteger IDENTITY_HITS = new AtomicInteger();
    private static final HttpServer IDENTITY = stub(IDENTITY_HITS, new AtomicReference<>());

    @LocalServerPort int port;

    @DynamicPropertySource
    static void profileAddress(DynamicPropertyRegistry registry) {
        registry.add("PROFILE_SERVICE_URL", () -> "http://localhost:" + PROFILE.getAddress().getPort());
        // Stub riêng cho company-service: /staff/companies phải tới đây, không lọt sang profile-service.
        registry.add("COMPANY_SERVICE_URL", () -> "http://localhost:" + COMPANY.getAddress().getPort());
        // Stub identity-service: GET /admin/users (danh sách tài khoản) phải tới đây, không sang profile-service.
        registry.add("IDENTITY_SERVICE_URL", () -> "http://localhost:" + IDENTITY.getAddress().getPort());
    }

    @AfterAll
    static void stopStubs() {
        IDENTITY.stop(0);
        PROFILE.stop(0);
        COMPANY.stop(0);
    }

    @BeforeEach
    void reset() {
        RECEIVED_PATH.set(null);
        HITS.set(0);
        COMPANY_HITS.set(0);
        IDENTITY_HITS.set(0);
    }

    @ParameterizedTest
    @CsvSource({
            "/api/v1/admin/skills, /admin/skills",
            "/api/v1/admin/skills/1, /admin/skills/1",
            "/api/v1/admin/score-weights, /admin/score-weights",
            "/api/v1/admin/profiles/1, /admin/profiles/1",
            "/api/v1/admin/evidences?userId=1, /admin/evidences",
            "/api/v1/admin/data-reports?status=OPEN, /admin/data-reports",
            "/api/v1/admin/change-logs?entity=SKILL, /admin/change-logs",
            "/api/v1/me/data-reports, /me/data-reports",
            "/api/v1/score-weights, /score-weights"
            // GET /api/v1/evaluation-templates thuộc assessment-service (DG-01), xem AssessmentRouteIntegrationTest.
    })
    void adminRoutesReachProfileService(String gatewayPath, String servicePath) throws Exception {
        HttpResponse<String> response = get(gatewayPath);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(RECEIVED_PATH.get()).isEqualTo(servicePath);
    }

    private static final String USER_ID = "3f2b8c1e-5d4a-4e7b-9c10-1a2b3c4d5e6f";
    private static final String SKILL_ID = "9a8b7c6d-1e2f-4a3b-8c4d-5e6f7a8b9c0d";

    @ParameterizedTest
    @CsvSource({
            "PUT, /score",
            "DELETE, /score",
            "GET, /score/history"
    })
    void adminUserSkillScoreRoutesReachProfileService(String method, String suffix) throws Exception {
        String servicePath = "/admin/users/" + USER_ID + "/skills/" + SKILL_ID + suffix;

        HttpResponse<String> response = send(method, "/api/v1" + servicePath);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(RECEIVED_PATH.get()).isEqualTo(servicePath);
        assertThat(HITS.get()).isEqualTo(1);
        assertThat(COMPANY_HITS.get()).isZero();
        assertThat(IDENTITY_HITS.get()).isZero();
    }

    @Test
    void adminUserBadgesReachProfileServiceNotIdentity() throws Exception {
        String servicePath = "/admin/users/" + USER_ID + "/badges";

        HttpResponse<String> response = get("/api/v1" + servicePath + "?includeRevoked=true");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(RECEIVED_PATH.get()).isEqualTo(servicePath);
        assertThat(HITS.get()).isEqualTo(1);
        assertThat(IDENTITY_HITS.get()).isZero();
    }

    @Test
    void adminUserListStillGoesToIdentityService() throws Exception {
        HttpResponse<String> response = get("/api/v1/admin/users");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(IDENTITY_HITS.get()).isEqualTo(1);
        assertThat(HITS.get()).isZero();
    }

    @Test
    void staffCompaniesStillGoToCompanyService() throws Exception {
        HttpResponse<String> response = get("/api/v1/staff/companies");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(COMPANY_HITS.get()).isEqualTo(1);
        assertThat(HITS.get()).isZero();
    }

    private HttpResponse<String> get(String path) throws Exception {
        return send("GET", path);
    }

    private HttpResponse<String> send(String method, String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Authorization", "Bearer staff-test-token")
                .timeout(Duration.ofSeconds(10))
                .method(method, "PUT".equals(method)
                        ? HttpRequest.BodyPublishers.ofString("{}")
                        : HttpRequest.BodyPublishers.noBody())
                .build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static HttpServer stub(AtomicInteger hits, AtomicReference<String> receivedPath) {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/", exchange -> {
                hits.incrementAndGet();
                receivedPath.set(exchange.getRequestURI().getRawPath());
                byte[] body = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);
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
