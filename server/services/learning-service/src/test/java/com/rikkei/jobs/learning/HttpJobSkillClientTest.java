package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.learning.client.HttpJobSkillClient;
import com.rikkei.jobs.learning.client.JobRequirement;
import com.rikkei.jobs.learning.client.JobRequirements;
import com.rikkei.jobs.learning.config.AppProperties;
import com.rikkei.jobs.learning.exception.LearningErrorCode;
import com.rikkei.jobs.learning.exception.LearningException;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class HttpJobSkillClientTest {

    private static final String UNAVAILABLE_MESSAGE =
            "Không lấy được yêu cầu kỹ năng của JD, vui lòng thử lại.";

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

    private HttpJobSkillClient startServer(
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
        props.getCompany().setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
        props.getInternal().setServiceKey(serviceKey);
        return timeout == null
                ? new HttpJobSkillClient(props)
                : new HttpJobSkillClient(props, timeout);
    }

    private HttpJobSkillClient startServer(int status, String body, String serviceKey)
            throws IOException {
        return startServer(status, body, serviceKey, 0L, null);
    }

    private static void assertUnavailable(Throwable throwable) {
        assertThat(throwable).isInstanceOfSatisfying(LearningException.class, ex -> {
            assertThat(ex.getCode()).isEqualTo(LearningErrorCode.EXTERNAL_UNAVAILABLE);
            assertThat(ex.getMessage()).isEqualTo(UNAVAILABLE_MESSAGE);
        });
    }

    @Test
    void sendsOnlyInternalKeyAndMapsFields() throws Exception {
        UUID jobId = UUID.randomUUID();
        UUID javaSkill = UUID.randomUUID();
        UUID dockerSkill = UUID.randomUUID();
        String body = "{"
                + "\"jobId\":\"" + jobId + "\","
                + "\"title\":\"Java Backend Developer\","
                + "\"status\":\"APPROVED\","
                + "\"skills\":["
                + "{\"skillId\":\"" + javaSkill + "\",\"required\":true,\"minScore\":60},"
                + "{\"skillId\":\"" + dockerSkill + "\",\"required\":false,\"minScore\":40}"
                + "]"
                + "}";
        HttpJobSkillClient client = startServer(200, body, "internal-secret-key");

        JobRequirements result = client.jobRequirements(jobId);

        assertThat(calls.get()).isEqualTo(1);
        assertThat(method.get()).isEqualTo("GET");
        assertThat(path.get()).isEqualTo("/internal/jobs/" + jobId + "/skills");
        assertThat(internalKey.get()).isEqualTo("internal-secret-key");
        assertThat(authorization.get()).isNull();
        assertThat(result.jobId()).isEqualTo(jobId);
        assertThat(result.title()).isEqualTo("Java Backend Developer");
        assertThat(result.skills()).containsExactly(
                new JobRequirement(javaSkill, true, 60),
                new JobRequirement(dockerSkill, false, 40));
    }

    @Test
    void emptySkillsReturnsEmptyList() throws Exception {
        UUID jobId = UUID.randomUUID();
        String body = "{"
                + "\"jobId\":\"" + jobId + "\","
                + "\"title\":\"Thực tập sinh QA\","
                + "\"status\":\"CLOSED\","
                + "\"skills\":[]"
                + "}";
        HttpJobSkillClient client = startServer(200, body, "internal-secret-key");

        JobRequirements result = client.jobRequirements(jobId);

        assertThat(calls.get()).isEqualTo(1);
        assertThat(result.jobId()).isEqualTo(jobId);
        assertThat(result.title()).isEqualTo("Thực tập sinh QA");
        assertThat(result.skills()).isEmpty();
    }

    @Test
    void nullTitleMapsToEmptyString() throws Exception {
        UUID jobId = UUID.randomUUID();
        String body = "{"
                + "\"jobId\":\"" + jobId + "\","
                + "\"title\":null,"
                + "\"status\":\"APPROVED\","
                + "\"skills\":[]"
                + "}";
        HttpJobSkillClient client = startServer(200, body, "internal-secret-key");

        JobRequirements result = client.jobRequirements(jobId);

        assertThat(result.title()).isEmpty();
    }

    @Test
    void notFoundThrowsResourceNotFoundNotUnavailable() throws Exception {
        UUID jobId = UUID.randomUUID();
        HttpJobSkillClient client = startServer(
                404, "{\"code\":\"NOT_FOUND\",\"message\":\"Không tìm thấy JD\"}", "internal-secret-key");

        assertThatThrownBy(() -> client.jobRequirements(jobId))
                .isInstanceOf(ResourceNotFoundException.class)
                .isNotInstanceOf(LearningException.class)
                .hasMessage("Không tìm thấy JD");
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void serverErrorIsUnavailable() throws Exception {
        HttpJobSkillClient client =
                startServer(500, "{\"code\":\"INTERNAL_ERROR\"}", "internal-secret-key");

        assertThatThrownBy(() -> client.jobRequirements(UUID.randomUUID()))
                .satisfies(HttpJobSkillClientTest::assertUnavailable);
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void unauthorizedIsUnavailable() throws Exception {
        String secretKey = "super-secret-internal-key";
        HttpJobSkillClient client =
                startServer(401, "{\"code\":\"INVALID_SERVICE_KEY\"}", secretKey);

        assertThatThrownBy(() -> client.jobRequirements(UUID.randomUUID()))
                .satisfies(HttpJobSkillClientTest::assertUnavailable)
                .satisfies(ex -> assertThat(ex.getMessage()).doesNotContain(secretKey));
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void skillsMissingIsUnavailable() throws Exception {
        UUID jobId = UUID.randomUUID();
        String missingSkillsBody = "{\"jobId\":\"" + jobId + "\",\"title\":\"Java\"}";
        HttpJobSkillClient missingClient = startServer(200, missingSkillsBody, "internal-secret-key");

        assertThatThrownBy(() -> missingClient.jobRequirements(jobId))
                .satisfies(HttpJobSkillClientTest::assertUnavailable);

        server.stop(0);
        String nonArraySkillsBody = "{\"jobId\":\"" + jobId + "\",\"title\":\"Java\",\"skills\":{}}";
        HttpJobSkillClient nonArrayClient = startServer(200, nonArraySkillsBody, "internal-secret-key");

        assertThatThrownBy(() -> nonArrayClient.jobRequirements(jobId))
                .satisfies(HttpJobSkillClientTest::assertUnavailable);

        server.stop(0);
        HttpJobSkillClient emptyBodyClient = startServer(200, "", "internal-secret-key");

        assertThatThrownBy(() -> emptyBodyClient.jobRequirements(jobId))
                .satisfies(HttpJobSkillClientTest::assertUnavailable);
    }

    @Test
    void minScoreNotNumberIsUnavailable() throws Exception {
        UUID jobId = UUID.randomUUID();
        UUID validSkill = UUID.randomUUID();
        UUID badSkill = UUID.randomUUID();
        String stringScoreBody = "{"
                + "\"jobId\":\"" + jobId + "\","
                + "\"title\":\"Java\","
                + "\"skills\":["
                + "{\"skillId\":\"" + validSkill + "\",\"required\":true,\"minScore\":60},"
                + "{\"skillId\":\"" + badSkill + "\",\"required\":false,\"minScore\":\"40\"}"
                + "]"
                + "}";
        HttpJobSkillClient stringScoreClient = startServer(200, stringScoreBody, "internal-secret-key");

        assertThatThrownBy(() -> stringScoreClient.jobRequirements(jobId))
                .satisfies(HttpJobSkillClientTest::assertUnavailable);

        server.stop(0);
        String decimalScoreBody = "{"
                + "\"jobId\":\"" + jobId + "\","
                + "\"title\":\"Java\","
                + "\"skills\":["
                + "{\"skillId\":\"" + validSkill + "\",\"required\":true,\"minScore\":60.5}"
                + "]"
                + "}";
        HttpJobSkillClient decimalScoreClient = startServer(200, decimalScoreBody, "internal-secret-key");

        assertThatThrownBy(() -> decimalScoreClient.jobRequirements(jobId))
                .satisfies(HttpJobSkillClientTest::assertUnavailable);

        server.stop(0);
        String nullScoreBody = "{"
                + "\"jobId\":\"" + jobId + "\","
                + "\"title\":\"Java\","
                + "\"skills\":["
                + "{\"skillId\":\"" + validSkill + "\",\"required\":true,\"minScore\":null}"
                + "]"
                + "}";
        HttpJobSkillClient nullScoreClient = startServer(200, nullScoreBody, "internal-secret-key");

        assertThatThrownBy(() -> nullScoreClient.jobRequirements(jobId))
                .satisfies(HttpJobSkillClientTest::assertUnavailable);
    }

    @Test
    void requiredNotBooleanIsUnavailable() throws Exception {
        UUID jobId = UUID.randomUUID();
        UUID validSkill = UUID.randomUUID();
        UUID badSkill = UUID.randomUUID();
        String body = "{"
                + "\"jobId\":\"" + jobId + "\","
                + "\"title\":\"Java\","
                + "\"skills\":["
                + "{\"skillId\":\"" + validSkill + "\",\"required\":true,\"minScore\":60},"
                + "{\"skillId\":\"" + badSkill + "\",\"required\":\"true\",\"minScore\":40}"
                + "]"
                + "}";
        HttpJobSkillClient client = startServer(200, body, "internal-secret-key");

        assertThatThrownBy(() -> client.jobRequirements(jobId))
                .satisfies(HttpJobSkillClientTest::assertUnavailable);
    }

    @Test
    void skillIdNotUuidIsUnavailable() throws Exception {
        UUID jobId = UUID.randomUUID();
        UUID validSkill = UUID.randomUUID();
        String body = "{"
                + "\"jobId\":\"" + jobId + "\","
                + "\"title\":\"Java\","
                + "\"skills\":["
                + "{\"skillId\":\"" + validSkill + "\",\"required\":true,\"minScore\":60},"
                + "{\"skillId\":\"not-a-uuid\",\"required\":false,\"minScore\":40}"
                + "]"
                + "}";
        HttpJobSkillClient client = startServer(200, body, "internal-secret-key");

        assertThatThrownBy(() -> client.jobRequirements(jobId))
                .satisfies(HttpJobSkillClientTest::assertUnavailable);
    }

    @Test
    void blankServiceKeyIsUnavailableAndSendsNoRequest() throws Exception {
        String blankKey = "   \t  ";
        HttpJobSkillClient blankKeyClient = startServer(200, "{\"skills\":[]}", blankKey);

        assertThatThrownBy(() -> blankKeyClient.jobRequirements(UUID.randomUUID()))
                .satisfies(HttpJobSkillClientTest::assertUnavailable)
                .satisfies(ex -> assertThat(ex.getMessage()).doesNotContain(blankKey));
        assertThat(calls.get()).isZero();

        server.stop(0);
        HttpJobSkillClient nullKeyClient = startServer(200, "{\"skills\":[]}", null);

        assertThatThrownBy(() -> nullKeyClient.jobRequirements(UUID.randomUUID()))
                .satisfies(HttpJobSkillClientTest::assertUnavailable);
        assertThat(calls.get()).isZero();
    }

    @Test
    void timeoutIsUnavailable() throws Exception {
        UUID jobId = UUID.randomUUID();
        String body = "{\"jobId\":\"" + jobId + "\",\"title\":\"Java\",\"skills\":[]}";
        HttpJobSkillClient client =
                startServer(200, body, "internal-secret-key", 1500L, Duration.ofMillis(300));

        long startedAt = System.nanoTime();
        assertThatThrownBy(() -> client.jobRequirements(jobId))
                .satisfies(HttpJobSkillClientTest::assertUnavailable);
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);

        assertThat(elapsedMs).isLessThan(1200L);
        assertThat(calls.get()).isEqualTo(1);
    }
}
