package com.rikkei.jobs.assessment.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.assessment.client.LearningClient.LearningTarget;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/**
 * Kiểm thử {@link HttpLearningClient} bằng {@link HttpServer} của JDK: tra mã vị trí khi mục tiêu
 * là POSITION, bỏ qua tra mã khi là JOB, chuyển tiếp header Authorization, và rơi về
 * {@link Optional#empty()} (hoặc {@code positionCode = null}) khi learning-service gặp sự cố.
 */
@ExtendWith(OutputCaptureExtension.class)
class HttpLearningClientTest {

    private static final String POS_1_ID = "00000000-0000-0000-0004-000000000001";
    private static final String POS_2_ID = "00000000-0000-0000-0004-000000000002";
    private static final String TARGET_POSITIONS_JSON = "["
            + "{\"id\":\"" + POS_1_ID
            + "\",\"code\":\"JAVA_BACKEND_FRESHER\",\"name\":\"Java Backend Fresher\","
            + "\"description\":\"Backend Java\",\"skillCount\":8},"
            + "{\"id\":\"" + POS_2_ID
            + "\",\"code\":\"FRONTEND_REACT_FRESHER\",\"name\":\"Frontend ReactJS Fresher\","
            + "\"description\":\"Frontend React\",\"skillCount\":7}"
            + "]";

    private HttpServer server;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    private String startServer(
            int targetStatus, String targetBody, int positionsStatus, String positionsBody)
            throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/me/target", exchange -> respondJson(exchange, targetStatus, targetBody));
        server.createContext(
                "/target-positions", exchange -> respondJson(exchange, positionsStatus, positionsBody));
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
    void currentTarget_positionMatchesId_returnsPositionCode() throws Exception {
        String targetBody = "{\"type\":\"POSITION\",\"id\":\"" + POS_2_ID
                + "\",\"name\":\"Frontend ReactJS Fresher\"}";
        String baseUrl = startServer(200, targetBody, 200, TARGET_POSITIONS_JSON);
        HttpLearningClient client = new HttpLearningClient(baseUrl);

        Optional<LearningTarget> result = client.currentTarget("Bearer test-token");

        assertThat(result).contains(
                new LearningTarget("POSITION", "Frontend ReactJS Fresher", "FRONTEND_REACT_FRESHER"));
    }

    @Test
    void currentTarget_positionNotInTargetPositions_returnsNullPositionCode() throws Exception {
        String unknownId = "00000000-0000-0000-0004-000000000099";
        String targetBody = "{\"type\":\"POSITION\",\"id\":\"" + unknownId + "\",\"name\":\"DevOps Fresher\"}";
        String baseUrl = startServer(200, targetBody, 200, TARGET_POSITIONS_JSON);
        HttpLearningClient client = new HttpLearningClient(baseUrl);

        Optional<LearningTarget> result = client.currentTarget("Bearer test-token");

        assertThat(result).contains(new LearningTarget("POSITION", "DevOps Fresher", null));
    }

    @Test
    void currentTarget_positionWhenTargetPositionsFails_returnsNullPositionCode() throws Exception {
        String targetBody = "{\"type\":\"POSITION\",\"id\":\"" + POS_1_ID
                + "\",\"name\":\"Java Backend Fresher\"}";
        String baseUrl = startServer(200, targetBody, 500, "{\"code\":\"INTERNAL_ERROR\"}");
        HttpLearningClient client = new HttpLearningClient(baseUrl);

        Optional<LearningTarget> result = client.currentTarget("Bearer test-token");

        assertThat(result).contains(new LearningTarget("POSITION", "Java Backend Fresher", null));
    }

    @Test
    void currentTarget_jobTarget_returnsNullPositionCodeWithoutCallingPositions() throws Exception {
        AtomicInteger positionsCalls = new AtomicInteger();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/me/target", exchange -> respondJson(
                exchange,
                200,
                "{\"type\":\"JOB\",\"id\":\"00000000-0000-0000-0003-000000000007\",\"name\":\"Fresher Java\"}"));
        server.createContext("/target-positions", exchange -> {
            positionsCalls.incrementAndGet();
            respondJson(exchange, 200, TARGET_POSITIONS_JSON);
        });
        server.start();
        HttpLearningClient client =
                new HttpLearningClient("http://127.0.0.1:" + server.getAddress().getPort());

        Optional<LearningTarget> result = client.currentTarget("Bearer test-token");

        assertThat(result).contains(new LearningTarget("JOB", "Fresher Java", null));
        assertThat(positionsCalls.get()).isZero();
    }

    @Test
    void currentTarget_jobTargetWithNullName_preservesNullName() throws Exception {
        String targetBody = "{\"type\":\"JOB\",\"id\":\"00000000-0000-0000-0003-000000000007\",\"name\":null}";
        String baseUrl = startServer(200, targetBody, 200, TARGET_POSITIONS_JSON);
        HttpLearningClient client = new HttpLearningClient(baseUrl);

        Optional<LearningTarget> result = client.currentTarget("Bearer test-token");

        assertThat(result).contains(new LearningTarget("JOB", null, null));
    }

    @Test
    void currentTarget_status404_returnsEmptyWithoutWarn(CapturedOutput output) throws Exception {
        String baseUrl = startServer(
                404,
                "{\"code\":\"TARGET_NOT_SET\",\"message\":\"Bạn chưa chọn mục tiêu nghề nghiệp\"}",
                200,
                TARGET_POSITIONS_JSON);
        HttpLearningClient client = new HttpLearningClient(baseUrl);

        Optional<LearningTarget> result = client.currentTarget("Bearer secret-jwt-404");

        assertThat(result).isEmpty();
        assertThat(output.getAll()).doesNotContain("WARN");
        assertThat(output.getAll()).doesNotContain("secret-jwt-404");
    }

    @Test
    void currentTarget_status4xxOtherThan404_returnsEmptyAndWarnsWithoutToken(CapturedOutput output)
            throws Exception {
        String token = "Bearer super-secret-jwt-401";
        String baseUrl = startServer(
                401, "{\"code\":\"UNAUTHORIZED\",\"message\":\"Token hết hạn\"}", 200, TARGET_POSITIONS_JSON);
        HttpLearningClient client = new HttpLearningClient(baseUrl);

        Optional<LearningTarget> result = client.currentTarget(token);

        assertThat(result).isEmpty();
        assertThat(output.getAll()).contains("WARN");
        assertThat(output.getAll()).doesNotContain("super-secret-jwt-401");
    }

    @Test
    void currentTarget_status500_returnsEmptyAndWarnsWithoutToken(CapturedOutput output) throws Exception {
        String token = "Bearer super-secret-jwt-500";
        String baseUrl = startServer(
                500,
                "{\"code\":\"INTERNAL_ERROR\",\"message\":\"Lỗi cho " + token + "\"}",
                200,
                TARGET_POSITIONS_JSON);
        HttpLearningClient client = new HttpLearningClient(baseUrl);

        Optional<LearningTarget> result = client.currentTarget(token);

        assertThat(result).isEmpty();
        assertThat(output.getAll()).contains("WARN");
        assertThat(output.getAll()).doesNotContain("super-secret-jwt-500");
    }

    @Test
    void currentTarget_malformedJsonBody_returnsEmpty() throws Exception {
        String baseUrl = startServer(200, "{broken-json", 200, TARGET_POSITIONS_JSON);
        HttpLearningClient client = new HttpLearningClient(baseUrl);

        assertThat(client.currentTarget("Bearer test-token")).isEmpty();
    }

    @Test
    void currentTarget_unknownTypeOrNonObjectBody_returnsEmpty() throws Exception {
        String unknownTypeUrl = startServer(
                200, "{\"type\":\"COURSE\",\"id\":\"" + POS_1_ID + "\",\"name\":\"Java\"}", 200, TARGET_POSITIONS_JSON);
        assertThat(new HttpLearningClient(unknownTypeUrl).currentTarget("Bearer test-token")).isEmpty();

        server.stop(0);
        String arrayBodyUrl = startServer(200, "[]", 200, TARGET_POSITIONS_JSON);
        assertThat(new HttpLearningClient(arrayBodyUrl).currentTarget("Bearer test-token")).isEmpty();
    }

    @Test
    void currentTarget_forwardsAuthorizationHeaderToBothEndpoints() throws Exception {
        AtomicReference<String> targetAuth = new AtomicReference<>();
        AtomicReference<String> targetInternalKey = new AtomicReference<>();
        AtomicReference<String> positionsAuth = new AtomicReference<>();
        AtomicReference<String> positionsInternalKey = new AtomicReference<>();

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/me/target", exchange -> {
            targetAuth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            targetInternalKey.set(exchange.getRequestHeaders().getFirst("X-Internal-Key"));
            respondJson(
                    exchange,
                    200,
                    "{\"type\":\"POSITION\",\"id\":\"" + POS_1_ID + "\",\"name\":\"Java Backend Fresher\"}");
        });
        server.createContext("/target-positions", exchange -> {
            positionsAuth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            positionsInternalKey.set(exchange.getRequestHeaders().getFirst("X-Internal-Key"));
            respondJson(exchange, 200, TARGET_POSITIONS_JSON);
        });
        server.start();

        String expectedBearer = "Bearer eyJhbGciOiJIUzI1NiJ9.candidate.signature";
        HttpLearningClient client =
                new HttpLearningClient("http://127.0.0.1:" + server.getAddress().getPort());

        Optional<LearningTarget> result = client.currentTarget(expectedBearer);

        assertThat(result).contains(
                new LearningTarget("POSITION", "Java Backend Fresher", "JAVA_BACKEND_FRESHER"));
        assertThat(targetAuth.get()).isEqualTo(expectedBearer);
        assertThat(positionsAuth.get()).isEqualTo(expectedBearer);
        assertThat(targetInternalKey.get()).isNull();
        assertThat(positionsInternalKey.get()).isNull();
    }

    @Test
    void currentTarget_serverNotRunning_returnsEmpty(CapturedOutput output) throws Exception {
        HttpServer closed = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        int closedPort = closed.getAddress().getPort();
        closed.stop(0);

        String token = "Bearer closed-port-secret-token";
        HttpLearningClient client = new HttpLearningClient("http://127.0.0.1:" + closedPort);

        Optional<LearningTarget> result = client.currentTarget(token);

        assertThat(result).isEmpty();
        assertThat(output.getAll()).contains("WARN");
        assertThat(output.getAll()).doesNotContain("closed-port-secret-token");
    }

    @Test
    void currentTarget_readTimeout_returnsEmpty() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/me/target", exchange -> {
            try {
                Thread.sleep(800L);
                respondJson(
                        exchange,
                        200,
                        "{\"type\":\"JOB\",\"id\":\"00000000-0000-0000-0003-000000000007\",\"name\":\"Java\"}");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (IOException ignored) {
                // Client ngắt kết nối khi quá thời gian chờ đọc.
            } finally {
                exchange.close();
            }
        });
        server.start();

        HttpLearningClient client = new HttpLearningClient(
                "http://127.0.0.1:" + server.getAddress().getPort(),
                Duration.ofSeconds(1),
                Duration.ofMillis(200));

        assertThat(client.currentTarget("Bearer test-token")).isEmpty();
    }
}
