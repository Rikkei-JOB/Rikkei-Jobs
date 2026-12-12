package com.rikkei.jobs.assessment.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rikkei.jobs.assessment.client.ProfileSkillClient.OwnSkill;
import com.rikkei.jobs.assessment.client.ProfileSkillClient.SelfScoreItem;
import com.rikkei.jobs.assessment.client.ProfileSkillClient.SkillRef;
import com.rikkei.jobs.assessment.config.ExternalUnavailableException;
import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/**
 * Kiểm thử {@link HttpProfileSkillClient} bằng {@link HttpServer} của JDK: đọc danh mục kỹ năng
 * công khai, gửi điểm tự khai kèm header bảo mật và ánh xạ mã lỗi sang ngoại lệ miền.
 */
@ExtendWith(OutputCaptureExtension.class)
class HttpProfileSkillClientTest {

    private static final String UNAVAILABLE_MESSAGE =
            "Hệ thống hồ sơ kỹ năng tạm thời không phản hồi, vui lòng thử lại.";
    private static final String INVALID_DATA_MESSAGE =
            "Không ghi được điểm tự đánh giá: dữ liệu không hợp lệ với hồ sơ ứng viên.";

    private HttpServer server;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    private String startServer(String path, int status, String responseBody) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(path, exchange -> respondJson(exchange, status, responseBody));
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private static void respondJson(HttpExchange exchange, int status, String body) throws IOException {
        try {
            byte[] bytes = body == null ? new byte[0] : body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json; charset=UTF-8");
            if (bytes.length == 0) {
                exchange.sendResponseHeaders(status, -1);
            } else {
                exchange.sendResponseHeaders(status, bytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(bytes);
                }
            }
        } finally {
            exchange.close();
        }
    }

    @Test
    void listSkills_validArrayWithInactiveAndExtraFields_parsesAllItems() throws Exception {
        UUID javaId = UUID.fromString("11111111-1111-1111-1111-111111111111");
        UUID legacyId = UUID.fromString("22222222-2222-2222-2222-222222222222");
        AtomicReference<String> capturedMethod = new AtomicReference<>();
        AtomicReference<String> capturedPath = new AtomicReference<>();

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/skills", exchange -> {
            capturedMethod.set(exchange.getRequestMethod());
            capturedPath.set(exchange.getRequestURI().getPath());
            String json = "["
                    + "{\"id\":\"" + javaId
                    + "\",\"code\":\"JAVA\",\"name\":\"Java\",\"group\":\"BACKEND\",\"active\":true},"
                    + "{\"id\":\"" + legacyId
                    + "\",\"code\":\"ENGLISH\",\"name\":\"Tiếng Anh\",\"group\":\"SOFT_SKILL\",\"active\":false,\"extra\":123}"
                    + "]";
            respondJson(exchange, 200, json);
        });
        server.start();

        HttpProfileSkillClient client = new HttpProfileSkillClient(
                "http://127.0.0.1:" + server.getAddress().getPort(), "test-internal-key");

        List<SkillRef> result = client.listSkills();

        assertThat(capturedMethod.get()).isEqualTo("GET");
        assertThat(capturedPath.get()).isEqualTo("/skills");
        assertThat(result).containsExactly(
                new SkillRef(javaId, "JAVA", "Java", true),
                new SkillRef(legacyId, "ENGLISH", "Tiếng Anh", false));
    }

    @Test
    void listSkills_status5xx_throwsExternalUnavailable() throws Exception {
        String baseUrl = startServer("/skills", 502, "{\"code\":\"BAD_GATEWAY\"}");
        HttpProfileSkillClient client = new HttpProfileSkillClient(baseUrl, "test-internal-key");

        assertThatThrownBy(client::listSkills)
                .isInstanceOf(ExternalUnavailableException.class)
                .hasMessage(UNAVAILABLE_MESSAGE);
    }

    @Test
    void listSkills_nonArrayBody_throwsExternalUnavailable() throws Exception {
        String baseUrl = startServer("/skills", 200, "{\"items\":[]}");
        HttpProfileSkillClient client = new HttpProfileSkillClient(baseUrl, "test-internal-key");

        assertThatThrownBy(client::listSkills)
                .isInstanceOf(ExternalUnavailableException.class)
                .hasMessage(UNAVAILABLE_MESSAGE);
    }

    @Test
    void listSkills_readTimeout_throwsExternalUnavailable() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/skills", exchange -> {
            try {
                Thread.sleep(800L);
                respondJson(exchange, 200, "[]");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (IOException ignored) {
                // Client đóng kết nối khi quá thời gian chờ đọc.
            } finally {
                exchange.close();
            }
        });
        server.start();

        HttpProfileSkillClient client = new HttpProfileSkillClient(
                "http://127.0.0.1:" + server.getAddress().getPort(),
                "test-internal-key",
                Duration.ofSeconds(1),
                Duration.ofMillis(200));

        assertThatThrownBy(client::listSkills)
                .isInstanceOf(ExternalUnavailableException.class)
                .hasMessage(UNAVAILABLE_MESSAGE);
    }

    @Test
    void mergeSelfScores_validRequest_sendsMethodPathHeadersAndJsonArrayBody() throws Exception {
        UUID userId = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
        UUID skillId = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
        String expectedKey = "internal-secret-key";
        String expectedBearer = "Bearer candidate.jwt.token";

        AtomicReference<String> capturedMethod = new AtomicReference<>();
        AtomicReference<String> capturedPath = new AtomicReference<>();
        AtomicReference<String> capturedInternalKey = new AtomicReference<>();
        AtomicReference<String> capturedAuthorization = new AtomicReference<>();
        AtomicReference<String> capturedContentType = new AtomicReference<>();
        AtomicReference<String> capturedBody = new AtomicReference<>();

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/profiles/", exchange -> {
            capturedMethod.set(exchange.getRequestMethod());
            capturedPath.set(exchange.getRequestURI().getPath());
            capturedInternalKey.set(exchange.getRequestHeaders().getFirst("X-Internal-Key"));
            capturedAuthorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            capturedContentType.set(exchange.getRequestHeaders().getFirst("Content-Type"));
            capturedBody.set(
                    new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            respondJson(exchange, 200, "[]");
        });
        server.start();

        HttpProfileSkillClient client = new HttpProfileSkillClient(
                "http://127.0.0.1:" + server.getAddress().getPort(), expectedKey);

        client.mergeSelfScores(userId, List.of(new SelfScoreItem(skillId, 70)), expectedBearer);

        assertThat(capturedMethod.get()).isEqualTo("POST");
        assertThat(capturedPath.get()).isEqualTo("/internal/profiles/" + userId + "/self-scores");
        assertThat(capturedInternalKey.get()).isEqualTo(expectedKey);
        assertThat(capturedAuthorization.get()).isEqualTo(expectedBearer);
        assertThat(capturedContentType.get()).startsWith("application/json");
        assertThat(capturedBody.get())
                .isEqualTo("[{\"skillId\":\"" + skillId + "\",\"score\":70}]");
    }

    @Test
    void mergeSelfScores_status400_throwsBadRequest() throws Exception {
        UUID userId = UUID.randomUUID();
        AtomicInteger calls = new AtomicInteger();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/profiles/", exchange -> {
            calls.incrementAndGet();
            respondJson(exchange, 400, "{\"code\":\"BAD_REQUEST\",\"message\":\"Kỹ năng không hợp lệ\"}");
        });
        server.start();

        HttpProfileSkillClient client = new HttpProfileSkillClient(
                "http://127.0.0.1:" + server.getAddress().getPort(), "test-internal-key");

        assertThatThrownBy(() -> client.mergeSelfScores(
                        userId, List.of(new SelfScoreItem(UUID.randomUUID(), 70)), "Bearer token"))
                .isInstanceOf(BadRequestException.class)
                .hasMessage(INVALID_DATA_MESSAGE);
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void mergeSelfScores_status401_throwsExternalUnavailableAndLogsErrorWithoutSecrets(
            CapturedOutput output) throws Exception {
        UUID userId = UUID.randomUUID();
        String secretKey = "top-secret-service-key-401";
        String secretToken = "Bearer super-secret-jwt-401";
        String baseUrl = startServer(
                "/internal/profiles/",
                401,
                "{\"code\":\"UNAUTHORIZED\",\"message\":\"Echo " + secretKey + " " + secretToken + "\"}");
        HttpProfileSkillClient client = new HttpProfileSkillClient(baseUrl, secretKey);

        assertThatThrownBy(() -> client.mergeSelfScores(
                        userId, List.of(new SelfScoreItem(UUID.randomUUID(), 70)), secretToken))
                .isInstanceOf(ExternalUnavailableException.class)
                .hasMessage(UNAVAILABLE_MESSAGE);
        assertThat(output.getAll()).contains("ERROR");
        assertThat(output.getAll()).doesNotContain(secretKey);
        assertThat(output.getAll()).doesNotContain("super-secret-jwt-401");
    }

    @Test
    void mergeSelfScores_status403_throwsExternalUnavailableAndLogsErrorWithoutSecrets(
            CapturedOutput output) throws Exception {
        UUID userId = UUID.randomUUID();
        String secretKey = "top-secret-service-key-403";
        String secretToken = "Bearer super-secret-jwt-403";
        String baseUrl = startServer(
                "/internal/profiles/",
                403,
                "{\"code\":\"FORBIDDEN\",\"message\":\"Echo " + secretKey + " " + secretToken + "\"}");
        HttpProfileSkillClient client = new HttpProfileSkillClient(baseUrl, secretKey);

        assertThatThrownBy(() -> client.mergeSelfScores(
                        userId, List.of(new SelfScoreItem(UUID.randomUUID(), 70)), secretToken))
                .isInstanceOf(ExternalUnavailableException.class)
                .hasMessage(UNAVAILABLE_MESSAGE);
        assertThat(output.getAll()).contains("ERROR");
        assertThat(output.getAll()).doesNotContain(secretKey);
        assertThat(output.getAll()).doesNotContain("super-secret-jwt-403");
    }

    @Test
    void mergeSelfScores_status503_throwsExternalUnavailableWithoutRetryAndWithoutSecrets(
            CapturedOutput output) throws Exception {
        UUID userId = UUID.randomUUID();
        String secretKey = "top-secret-service-key-503";
        String secretToken = "Bearer super-secret-jwt-503";
        AtomicInteger calls = new AtomicInteger();

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/profiles/", exchange -> {
            calls.incrementAndGet();
            respondJson(
                    exchange,
                    503,
                    "{\"code\":\"UNAVAILABLE\",\"message\":\"Echo " + secretKey + " " + secretToken + "\"}");
        });
        server.start();

        HttpProfileSkillClient client = new HttpProfileSkillClient(
                "http://127.0.0.1:" + server.getAddress().getPort(), secretKey);

        assertThatThrownBy(() -> client.mergeSelfScores(
                        userId, List.of(new SelfScoreItem(UUID.randomUUID(), 70)), secretToken))
                .isInstanceOf(ExternalUnavailableException.class)
                .hasMessage(UNAVAILABLE_MESSAGE);
        assertThat(calls.get()).isEqualTo(1);
        assertThat(output.getAll()).doesNotContain(secretKey);
        assertThat(output.getAll()).doesNotContain("super-secret-jwt-503");
    }

    @Test
    void mergeSelfScores_blankServiceKey_throwsExternalUnavailableWithoutCallingServer()
            throws Exception {
        AtomicInteger calls = new AtomicInteger();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            calls.incrementAndGet();
            respondJson(exchange, 200, "[]");
        });
        server.start();

        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        HttpProfileSkillClient client = new HttpProfileSkillClient(baseUrl, "   ");

        assertThatThrownBy(() -> client.mergeSelfScores(
                        UUID.randomUUID(),
                        List.of(new SelfScoreItem(UUID.randomUUID(), 70)),
                        "Bearer token"))
                .isInstanceOf(ExternalUnavailableException.class)
                .hasMessage(UNAVAILABLE_MESSAGE);
        assertThat(calls.get()).isZero();
    }

    @Test
    void readOwnSkills_validArrayWithScoreVariantsAndZero_parsesInOrderAndForwardsOnlyAuthHeader()
            throws Exception {
        UUID javaId = UUID.fromString("11111111-1111-1111-1111-111111111111");
        UUID sqlId = UUID.fromString("22222222-2222-2222-2222-222222222222");
        UUID reactId = UUID.fromString("33333333-3333-3333-3333-333333333333");
        UUID dockerId = UUID.fromString("44444444-4444-4444-4444-444444444444");
        UUID gitId = UUID.fromString("55555555-5555-5555-5555-555555555555");
        String expectedBearer = "Bearer candidate.own.skills.jwt";

        AtomicReference<String> capturedMethod = new AtomicReference<>();
        AtomicReference<String> capturedPath = new AtomicReference<>();
        AtomicReference<String> capturedAuthorization = new AtomicReference<>();
        AtomicReference<Boolean> hasInternalKeyHeader = new AtomicReference<>();

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/profiles/me/skills", exchange -> {
            capturedMethod.set(exchange.getRequestMethod());
            capturedPath.set(exchange.getRequestURI().getPath());
            capturedAuthorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            hasInternalKeyHeader.set(exchange.getRequestHeaders().containsKey("X-Internal-Key"));
            String json = "["
                    + "{\"skill\":{\"id\":\"" + javaId
                    + "\",\"code\":\"JAVA\",\"name\":\"Java\",\"group\":\"BACKEND\",\"active\":true},"
                    + "\"verifiedScore\":82.000000,\"selfScore\":70.123456,"
                    + "\"level\":\"ADVANCED\",\"evidences\":[{\"source\":\"LMS\"}]},"
                    + "{\"skill\":{\"id\":\"" + sqlId
                    + "\",\"code\":\"SQL\",\"name\":\"SQL\",\"group\":\"DATABASE\",\"active\":false},"
                    + "\"verifiedScore\":65.500000,\"selfScore\":null,\"level\":\"INTERMEDIATE\",\"evidences\":[]},"
                    + "{\"skill\":{\"id\":\"" + reactId
                    + "\",\"code\":\"REACT\",\"name\":\"ReactJS\"},"
                    + "\"verifiedScore\":null,\"selfScore\":80.000000,\"level\":null,\"evidences\":[]},"
                    + "{\"skill\":{\"id\":\"" + dockerId
                    + "\",\"code\":\"DOCKER\",\"name\":\"Docker\"},"
                    + "\"verifiedScore\":null},"
                    + "{\"skill\":{\"id\":\"" + gitId
                    + "\",\"code\":\"GIT\",\"name\":\"Git\"},"
                    + "\"verifiedScore\":0,\"selfScore\":0.000000}"
                    + "]";
            respondJson(exchange, 200, json);
        });
        server.start();

        HttpProfileSkillClient client = new HttpProfileSkillClient(
                "http://127.0.0.1:" + server.getAddress().getPort(),
                "configured-internal-key",
                Duration.ofSeconds(1),
                Duration.ofSeconds(2));

        List<OwnSkill> result = client.readOwnSkills(expectedBearer);

        assertThat(capturedMethod.get()).isEqualTo("GET");
        assertThat(capturedPath.get()).isEqualTo("/profiles/me/skills");
        assertThat(capturedAuthorization.get()).isEqualTo(expectedBearer);
        assertThat(hasInternalKeyHeader.get()).isFalse();
        assertThat(result).containsExactly(
                new OwnSkill(
                        javaId,
                        "JAVA",
                        "Java",
                        new BigDecimal("82.000000"),
                        new BigDecimal("70.123456")),
                new OwnSkill(sqlId, "SQL", "SQL", new BigDecimal("65.500000"), null),
                new OwnSkill(reactId, "REACT", "ReactJS", null, new BigDecimal("80.000000")),
                new OwnSkill(dockerId, "DOCKER", "Docker", null, null),
                new OwnSkill(gitId, "GIT", "Git", BigDecimal.ZERO, new BigDecimal("0.000000")));
        assertThat(result.get(4).verifiedScore()).isNotNull().isEqualByComparingTo("0");
        assertThat(result.get(4).selfScore()).isNotNull().isEqualByComparingTo("0");
    }

    @Test
    void readOwnSkills_blankServiceKey_succeedsNormally() throws Exception {
        UUID javaId = UUID.fromString("11111111-1111-1111-1111-111111111111");
        AtomicReference<String> capturedAuthorization = new AtomicReference<>();
        AtomicReference<Boolean> hasInternalKeyHeader = new AtomicReference<>();

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/profiles/me/skills", exchange -> {
            capturedAuthorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            hasInternalKeyHeader.set(exchange.getRequestHeaders().containsKey("X-Internal-Key"));
            String json = "[{\"skill\":{\"id\":\"" + javaId
                    + "\",\"code\":\"JAVA\",\"name\":\"Java\"},\"verifiedScore\":75,\"selfScore\":80}]";
            respondJson(exchange, 200, json);
        });
        server.start();

        HttpProfileSkillClient client = new HttpProfileSkillClient(
                "http://127.0.0.1:" + server.getAddress().getPort(),
                "   ",
                Duration.ofSeconds(1),
                Duration.ofSeconds(2));

        List<OwnSkill> result = client.readOwnSkills("Bearer token-with-blank-key");

        assertThat(capturedAuthorization.get()).isEqualTo("Bearer token-with-blank-key");
        assertThat(hasInternalKeyHeader.get()).isFalse();
        assertThat(result).containsExactly(
                new OwnSkill(
                        javaId,
                        "JAVA",
                        "Java",
                        BigDecimal.valueOf(75),
                        BigDecimal.valueOf(80)));
    }

    @Test
    void readOwnSkills_status401_throwsExternalUnavailableWithoutLeakingToken(
            CapturedOutput output) throws Exception {
        String secretKey = "internal-secret-read-401";
        String rawJwt = "candidate-secret-jwt-read-401";
        String bearerToken = "Bearer " + rawJwt;
        String baseUrl = startServer(
                "/profiles/me/skills",
                401,
                "{\"code\":\"UNAUTHORIZED\",\"message\":\"Echo " + secretKey + " " + bearerToken + "\"}");
        HttpProfileSkillClient client = new HttpProfileSkillClient(
                baseUrl, secretKey, Duration.ofSeconds(1), Duration.ofSeconds(2));

        assertThatThrownBy(() -> client.readOwnSkills(bearerToken))
                .isInstanceOf(ExternalUnavailableException.class)
                .hasMessage(UNAVAILABLE_MESSAGE);
        assertThat(output.getAll()).contains("ERROR");
        assertThat(output.getAll()).doesNotContain(secretKey);
        assertThat(output.getAll()).doesNotContain(rawJwt);
    }

    @Test
    void readOwnSkills_status403_throwsExternalUnavailableWithoutLeakingToken(
            CapturedOutput output) throws Exception {
        String secretKey = "internal-secret-read-403";
        String rawJwt = "candidate-secret-jwt-read-403";
        String bearerToken = "Bearer " + rawJwt;
        String baseUrl = startServer(
                "/profiles/me/skills",
                403,
                "{\"code\":\"FORBIDDEN\",\"message\":\"Echo " + secretKey + " " + bearerToken + "\"}");
        HttpProfileSkillClient client = new HttpProfileSkillClient(
                baseUrl, secretKey, Duration.ofSeconds(1), Duration.ofSeconds(2));

        assertThatThrownBy(() -> client.readOwnSkills(bearerToken))
                .isInstanceOf(ExternalUnavailableException.class)
                .hasMessage(UNAVAILABLE_MESSAGE);
        assertThat(output.getAll()).contains("ERROR");
        assertThat(output.getAll()).doesNotContain(secretKey);
        assertThat(output.getAll()).doesNotContain(rawJwt);
    }

    @Test
    void readOwnSkills_status404_throwsExternalUnavailableWithoutLeakingToken(
            CapturedOutput output) throws Exception {
        String secretKey = "internal-secret-read-404";
        String rawJwt = "candidate-secret-jwt-read-404";
        String bearerToken = "Bearer " + rawJwt;
        String baseUrl = startServer(
                "/profiles/me/skills",
                404,
                "{\"code\":\"NOT_FOUND\",\"message\":\"Echo " + rawJwt + "\"}");
        HttpProfileSkillClient client = new HttpProfileSkillClient(
                baseUrl, secretKey, Duration.ofSeconds(1), Duration.ofSeconds(2));

        assertThatThrownBy(() -> client.readOwnSkills(bearerToken))
                .isInstanceOf(ExternalUnavailableException.class)
                .hasMessage(UNAVAILABLE_MESSAGE);
        assertThat(output.getAll()).contains("ERROR");
        assertThat(output.getAll()).doesNotContain(rawJwt);
    }

    @Test
    void readOwnSkills_status500_throwsExternalUnavailableWithoutRetryAndWithoutLeakingToken(
            CapturedOutput output) throws Exception {
        String secretKey = "internal-secret-read-500";
        String rawJwt = "candidate-secret-jwt-read-500";
        String bearerToken = "Bearer " + rawJwt;
        AtomicInteger calls = new AtomicInteger();

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/profiles/me/skills", exchange -> {
            calls.incrementAndGet();
            respondJson(
                    exchange,
                    500,
                    "{\"code\":\"INTERNAL_ERROR\",\"message\":\"Echo " + secretKey + " " + bearerToken + "\"}");
        });
        server.start();

        HttpProfileSkillClient client = new HttpProfileSkillClient(
                "http://127.0.0.1:" + server.getAddress().getPort(),
                secretKey,
                Duration.ofSeconds(1),
                Duration.ofSeconds(2));

        assertThatThrownBy(() -> client.readOwnSkills(bearerToken))
                .isInstanceOf(ExternalUnavailableException.class)
                .hasMessage(UNAVAILABLE_MESSAGE);
        assertThat(calls.get()).isEqualTo(1);
        assertThat(output.getAll()).contains("ERROR");
        assertThat(output.getAll()).doesNotContain(secretKey);
        assertThat(output.getAll()).doesNotContain(rawJwt);
    }

    @Test
    void readOwnSkills_objectBodyInsteadOfArray_throwsExternalUnavailable() throws Exception {
        String baseUrl = startServer("/profiles/me/skills", 200, "{\"items\":[]}");
        HttpProfileSkillClient client = new HttpProfileSkillClient(
                baseUrl, "test-internal-key", Duration.ofSeconds(1), Duration.ofSeconds(2));

        assertThatThrownBy(() -> client.readOwnSkills("Bearer token"))
                .isInstanceOf(ExternalUnavailableException.class)
                .hasMessage(UNAVAILABLE_MESSAGE);
    }

    @Test
    void readOwnSkills_missingSkillId_throwsExternalUnavailable() throws Exception {
        String baseUrl = startServer(
                "/profiles/me/skills",
                200,
                "[{\"skill\":{\"code\":\"JAVA\",\"name\":\"Java\"},\"verifiedScore\":82,\"selfScore\":70}]");
        HttpProfileSkillClient client = new HttpProfileSkillClient(
                baseUrl, "test-internal-key", Duration.ofSeconds(1), Duration.ofSeconds(2));

        assertThatThrownBy(() -> client.readOwnSkills("Bearer token"))
                .isInstanceOf(ExternalUnavailableException.class)
                .hasMessage(UNAVAILABLE_MESSAGE);
    }

    @Test
    void readOwnSkills_invalidSkillIdUuid_throwsExternalUnavailable() throws Exception {
        String baseUrl = startServer(
                "/profiles/me/skills",
                200,
                "[{\"skill\":{\"id\":\"not-a-uuid\",\"code\":\"JAVA\",\"name\":\"Java\"},\"verifiedScore\":82,\"selfScore\":70}]");
        HttpProfileSkillClient client = new HttpProfileSkillClient(
                baseUrl, "test-internal-key", Duration.ofSeconds(1), Duration.ofSeconds(2));

        assertThatThrownBy(() -> client.readOwnSkills("Bearer token"))
                .isInstanceOf(ExternalUnavailableException.class)
                .hasMessage(UNAVAILABLE_MESSAGE);
    }

    @Test
    void readOwnSkills_stringVerifiedScore_throwsExternalUnavailable() throws Exception {
        UUID javaId = UUID.fromString("11111111-1111-1111-1111-111111111111");
        String baseUrl = startServer(
                "/profiles/me/skills",
                200,
                "[{\"skill\":{\"id\":\"" + javaId
                        + "\",\"code\":\"JAVA\",\"name\":\"Java\"},\"verifiedScore\":\"82.0\",\"selfScore\":70}]");
        HttpProfileSkillClient client = new HttpProfileSkillClient(
                baseUrl, "test-internal-key", Duration.ofSeconds(1), Duration.ofSeconds(2));

        assertThatThrownBy(() -> client.readOwnSkills("Bearer token"))
                .isInstanceOf(ExternalUnavailableException.class)
                .hasMessage(UNAVAILABLE_MESSAGE);
    }

    @Test
    void readOwnSkills_stringSelfScore_throwsExternalUnavailable() throws Exception {
        UUID javaId = UUID.fromString("11111111-1111-1111-1111-111111111111");
        String baseUrl = startServer(
                "/profiles/me/skills",
                200,
                "[{\"skill\":{\"id\":\"" + javaId
                        + "\",\"code\":\"JAVA\",\"name\":\"Java\"},\"verifiedScore\":82,\"selfScore\":\"70\"}]");
        HttpProfileSkillClient client = new HttpProfileSkillClient(
                baseUrl, "test-internal-key", Duration.ofSeconds(1), Duration.ofSeconds(2));

        assertThatThrownBy(() -> client.readOwnSkills("Bearer token"))
                .isInstanceOf(ExternalUnavailableException.class)
                .hasMessage(UNAVAILABLE_MESSAGE);
    }

    @Test
    void readOwnSkills_nonObjectArrayElement_throwsExternalUnavailable() throws Exception {
        String baseUrl = startServer("/profiles/me/skills", 200, "[\"invalid-item\"]");
        HttpProfileSkillClient client = new HttpProfileSkillClient(
                baseUrl, "test-internal-key", Duration.ofSeconds(1), Duration.ofSeconds(2));

        assertThatThrownBy(() -> client.readOwnSkills("Bearer token"))
                .isInstanceOf(ExternalUnavailableException.class)
                .hasMessage(UNAVAILABLE_MESSAGE);
    }

    @Test
    void readOwnSkills_readTimeout_throwsExternalUnavailable() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/profiles/me/skills", exchange -> {
            try {
                Thread.sleep(800L);
                respondJson(exchange, 200, "[]");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (IOException ignored) {
                // Client đóng kết nối khi quá thời gian chờ đọc.
            } finally {
                exchange.close();
            }
        });
        server.start();

        HttpProfileSkillClient client = new HttpProfileSkillClient(
                "http://127.0.0.1:" + server.getAddress().getPort(),
                "test-internal-key",
                Duration.ofSeconds(1),
                Duration.ofMillis(200));

        assertThatThrownBy(() -> client.readOwnSkills("Bearer token"))
                .isInstanceOf(ExternalUnavailableException.class)
                .hasMessage(UNAVAILABLE_MESSAGE);
    }
}
