package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.learning.client.HttpLmsCourseClient;
import com.rikkei.jobs.learning.client.LmsCourse;
import com.rikkei.jobs.learning.client.LmsEnrollment;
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
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

class HttpLmsCourseClientTest {

    private static final String UNAVAILABLE_MESSAGE =
            "Không kết nối được hệ thống LMS, vui lòng thử lại.";
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private HttpServer server;
    private final AtomicInteger calls = new AtomicInteger();
    private final AtomicReference<String> method = new AtomicReference<>();
    private final AtomicReference<String> path = new AtomicReference<>();
    private final AtomicReference<String> rawPath = new AtomicReference<>();
    private final AtomicReference<String> query = new AtomicReference<>();
    private final AtomicReference<String> serviceKeyHeader = new AtomicReference<>();
    private final AtomicReference<String> contentTypeHeader = new AtomicReference<>();
    private final AtomicReference<String> requestBody = new AtomicReference<>();

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    private HttpLmsCourseClient startServer(
            int status, String body, String serviceKey, long delayMs, Duration timeout)
            throws IOException {
        resetRecordedRequest();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            calls.incrementAndGet();
            method.set(exchange.getRequestMethod());
            path.set(exchange.getRequestURI().getPath());
            rawPath.set(exchange.getRequestURI().getRawPath());
            query.set(exchange.getRequestURI().getRawQuery());
            serviceKeyHeader.set(exchange.getRequestHeaders().getFirst("X-Service-Key"));
            contentTypeHeader.set(exchange.getRequestHeaders().getFirst("Content-Type"));
            try {
                byte[] reqBytes = exchange.getRequestBody().readAllBytes();
                requestBody.set(new String(reqBytes, StandardCharsets.UTF_8));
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
        props.getLms().setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
        props.getLms().setServiceKey(serviceKey);
        return timeout == null
                ? new HttpLmsCourseClient(props)
                : new HttpLmsCourseClient(props, timeout);
    }

    private HttpLmsCourseClient startServer(int status, String body, String serviceKey)
            throws IOException {
        return startServer(status, body, serviceKey, 0L, null);
    }

    private void resetRecordedRequest() {
        calls.set(0);
        method.set(null);
        path.set(null);
        rawPath.set(null);
        query.set(null);
        serviceKeyHeader.set(null);
        contentTypeHeader.set(null);
        requestBody.set(null);
    }

    private static void assertUnavailable(Throwable throwable) {
        assertThat(throwable).isInstanceOfSatisfying(LearningException.class, ex -> {
            assertThat(ex.getCode()).isEqualTo(LearningErrorCode.EXTERNAL_UNAVAILABLE);
            assertThat(ex.getMessage()).isEqualTo(UNAVAILABLE_MESSAGE);
        });
    }

    @Test
    void courses_twoCourses_mapsFieldsAndSendsServiceKey() throws Exception {
        String body = "["
                + "{\"courseId\":\"C-101\",\"name\":\"Lập trình Java\",\"skills\":[\"JAVA\",\"OOP\"],\"level\":\"Khá\"},"
                + "{\"courseId\":\"C-102\",\"name\":\"Cơ sở dữ liệu\",\"skills\":[\"SQL\"],\"level\":null}"
                + "]";
        HttpLmsCourseClient client = startServer(200, body, "lms-test-key");

        List<LmsCourse> result = client.courses();

        assertThat(calls.get()).isEqualTo(1);
        assertThat(method.get()).isEqualTo("GET");
        assertThat(path.get()).isEqualTo("/lms/courses");
        assertThat(query.get()).isNull();
        assertThat(serviceKeyHeader.get()).isEqualTo("lms-test-key");
        assertThat(result).containsExactly(
                new LmsCourse("C-101", "Lập trình Java", List.of("JAVA", "OOP"), "Khá"),
                new LmsCourse("C-102", "Cơ sở dữ liệu", List.of("SQL"), ""));
    }

    @Test
    void courses_emptyArray_returnsEmptyList() throws Exception {
        HttpLmsCourseClient client = startServer(200, "[]", "lms-test-key");

        List<LmsCourse> result = client.courses();

        assertThat(calls.get()).isEqualTo(1);
        assertThat(method.get()).isEqualTo("GET");
        assertThat(path.get()).isEqualTo("/lms/courses");
        assertThat(result).isEmpty();
    }

    @Test
    void courses_invalidCourseFieldsOrNotFound_throwsUnavailable() throws Exception {
        HttpLmsCourseClient blankIdClient = startServer(
                200, "[{\"courseId\":\"  \",\"name\":\"Khoá A\",\"skills\":[]}]", "lms-test-key");
        assertThatThrownBy(blankIdClient::courses)
                .satisfies(HttpLmsCourseClientTest::assertUnavailable);

        server.stop(0);
        HttpLmsCourseClient badSkillsClient = startServer(
                200, "[{\"courseId\":\"C-1\",\"name\":\"Khoá A\",\"skills\":[123]}]", "lms-test-key");
        assertThatThrownBy(badSkillsClient::courses)
                .satisfies(HttpLmsCourseClientTest::assertUnavailable);

        server.stop(0);
        HttpLmsCourseClient notFoundClient = startServer(
                404, "{\"code\":\"NOT_FOUND\",\"message\":\"Không tìm thấy\"}", "lms-test-key");
        assertThatThrownBy(notFoundClient::courses)
                .satisfies(HttpLmsCourseClientTest::assertUnavailable);
    }

    @Test
    void enroll_created201_sendsJsonBodyAndMapsEnrollment() throws Exception {
        Instant enrolledAt = Instant.parse("2026-12-11T09:30:00Z");
        String body = "{"
                + "\"lmsUserId\":\"lms-sv-001\","
                + "\"courseId\":\"C-201\","
                + "\"progress\":0,"
                + "\"score\":null,"
                + "\"status\":\"ENROLLED\","
                + "\"enrolledAt\":\"2026-12-11T09:30:00Z\""
                + "}";
        HttpLmsCourseClient client = startServer(201, body, "lms-test-key");

        LmsEnrollment result = client.enroll("lms-sv-001", "C-201");

        assertThat(calls.get()).isEqualTo(1);
        assertThat(method.get()).isEqualTo("POST");
        assertThat(path.get()).isEqualTo("/lms/enrollments");
        assertThat(serviceKeyHeader.get()).isEqualTo("lms-test-key");
        assertThat(contentTypeHeader.get()).startsWith("application/json");
        JsonNode sentJson = OBJECT_MAPPER.readTree(requestBody.get());
        assertThat(sentJson.size()).isEqualTo(2);
        assertThat(sentJson.get("lmsUserId").textValue()).isEqualTo("lms-sv-001");
        assertThat(sentJson.get("courseId").textValue()).isEqualTo("C-201");

        assertThat(result).isEqualTo(
                new LmsEnrollment("lms-sv-001", "C-201", 0, null, "ENROLLED", enrolledAt));
    }

    @Test
    void enroll_conflict409_throwsAlreadyEnrolled() throws Exception {
        HttpLmsCourseClient client = startServer(
                409,
                "{\"code\":\"ALREADY_ENROLLED\",\"message\":\"Học viên đã ghi danh\"}",
                "lms-test-key");

        assertThatThrownBy(() -> client.enroll("lms-sv-001", "C-201"))
                .isInstanceOfSatisfying(LearningException.class, ex -> {
                    assertThat(ex.getCode()).isEqualTo(LearningErrorCode.ALREADY_ENROLLED);
                    assertThat(ex.getMessage())
                            .isEqualTo(LearningErrorCode.ALREADY_ENROLLED.defaultMessage());
                });
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void enroll_notFound404_throwsResourceNotFoundException() throws Exception {
        HttpLmsCourseClient client = startServer(
                404,
                "{\"code\":\"NOT_FOUND\",\"message\":\"Không tìm thấy\"}",
                "lms-test-key");

        assertThatThrownBy(() -> client.enroll("lms-sv-001", "C-999"))
                .isInstanceOf(ResourceNotFoundException.class)
                .isNotInstanceOf(LearningException.class)
                .hasMessage("Không tìm thấy khoá học hoặc tài khoản LMS");
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void enroll_serverError500_throwsUnavailableWithoutRetry() throws Exception {
        HttpLmsCourseClient client = startServer(
                500, "{\"code\":\"INTERNAL_ERROR\"}", "lms-test-key");

        assertThatThrownBy(() -> client.enroll("lms-sv-001", "C-201"))
                .satisfies(HttpLmsCourseClientTest::assertUnavailable);
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void enroll_mismatchedCourseIdOrUserId_throwsUnavailable() throws Exception {
        String wrongCourseBody = "{"
                + "\"lmsUserId\":\"lms-sv-001\","
                + "\"courseId\":\"C-OTHER\","
                + "\"progress\":0,"
                + "\"score\":null,"
                + "\"status\":\"ENROLLED\","
                + "\"enrolledAt\":\"2026-12-11T09:30:00Z\""
                + "}";
        HttpLmsCourseClient wrongCourseClient = startServer(201, wrongCourseBody, "lms-test-key");

        assertThatThrownBy(() -> wrongCourseClient.enroll("lms-sv-001", "C-201"))
                .satisfies(HttpLmsCourseClientTest::assertUnavailable);

        server.stop(0);
        String wrongUserBody = "{"
                + "\"lmsUserId\":\"lms-sv-999\","
                + "\"courseId\":\"C-201\","
                + "\"progress\":0,"
                + "\"score\":null,"
                + "\"status\":\"ENROLLED\","
                + "\"enrolledAt\":\"2026-12-11T09:30:00Z\""
                + "}";
        HttpLmsCourseClient wrongUserClient = startServer(201, wrongUserBody, "lms-test-key");

        assertThatThrownBy(() -> wrongUserClient.enroll("lms-sv-001", "C-201"))
                .satisfies(HttpLmsCourseClientTest::assertUnavailable);
    }

    @Test
    void enrollments_twoRecordsWithScoreAndNull_mapsCorrectly() throws Exception {
        String body = "["
                + "{"
                + "\"lmsUserId\":\"lms-sv-001\","
                + "\"courseId\":\"C-101\","
                + "\"progress\":100,"
                + "\"score\":8.5,"
                + "\"status\":\"COMPLETED\","
                + "\"enrolledAt\":\"2026-12-10T08:00:00Z\""
                + "},"
                + "{"
                + "\"lmsUserId\":\"lms-sv-001\","
                + "\"courseId\":\"C-102\","
                + "\"progress\":35,"
                + "\"score\":null,"
                + "\"status\":\"IN_PROGRESS\","
                + "\"enrolledAt\":\"2026-12-11T10:15:00Z\""
                + "}"
                + "]";
        HttpLmsCourseClient client = startServer(200, body, "lms-test-key");

        List<LmsEnrollment> result = client.enrollments("lms-sv-001");

        assertThat(calls.get()).isEqualTo(1);
        assertThat(method.get()).isEqualTo("GET");
        assertThat(path.get()).isEqualTo("/lms/enrollments/lms-sv-001");
        assertThat(serviceKeyHeader.get()).isEqualTo("lms-test-key");
        assertThat(result).hasSize(2);

        LmsEnrollment first = result.get(0);
        assertThat(first.lmsUserId()).isEqualTo("lms-sv-001");
        assertThat(first.courseId()).isEqualTo("C-101");
        assertThat(first.progress()).isEqualTo(100);
        assertThat(first.score()).isEqualByComparingTo(new BigDecimal("8.5"));
        assertThat(first.status()).isEqualTo("COMPLETED");
        assertThat(first.enrolledAt()).isEqualTo(Instant.parse("2026-12-10T08:00:00Z"));

        LmsEnrollment second = result.get(1);
        assertThat(second.lmsUserId()).isEqualTo("lms-sv-001");
        assertThat(second.courseId()).isEqualTo("C-102");
        assertThat(second.progress()).isEqualTo(35);
        assertThat(second.score()).isNull();
        assertThat(second.status()).isEqualTo("IN_PROGRESS");
        assertThat(second.enrolledAt()).isEqualTo(Instant.parse("2026-12-11T10:15:00Z"));
    }

    @Test
    void enrollments_emptyArrayAndPathEncoding_returnsEmptyList() throws Exception {
        HttpLmsCourseClient client = startServer(200, "[]", "lms-test-key");

        List<LmsEnrollment> result = client.enrollments("lms sv 001");

        assertThat(calls.get()).isEqualTo(1);
        assertThat(method.get()).isEqualTo("GET");
        assertThat(rawPath.get()).isEqualTo("/lms/enrollments/lms%20sv%20001");
        assertThat(result).isEmpty();
    }

    @Test
    void enrollments_unknownStatus_throwsUnavailable() throws Exception {
        String body = "[{"
                + "\"lmsUserId\":\"lms-sv-001\","
                + "\"courseId\":\"C-101\","
                + "\"progress\":100,"
                + "\"score\":9.0,"
                + "\"status\":\"DONE\","
                + "\"enrolledAt\":\"2026-12-10T08:00:00Z\""
                + "}]";
        HttpLmsCourseClient client = startServer(200, body, "lms-test-key");

        assertThatThrownBy(() -> client.enrollments("lms-sv-001"))
                .satisfies(HttpLmsCourseClientTest::assertUnavailable);
    }

    @Test
    void enrollments_nonIntegralProgress_throwsUnavailable() throws Exception {
        String body = "[{"
                + "\"lmsUserId\":\"lms-sv-001\","
                + "\"courseId\":\"C-101\","
                + "\"progress\":12.5,"
                + "\"score\":null,"
                + "\"status\":\"IN_PROGRESS\","
                + "\"enrolledAt\":\"2026-12-10T08:00:00Z\""
                + "}]";
        HttpLmsCourseClient client = startServer(200, body, "lms-test-key");

        assertThatThrownBy(() -> client.enrollments("lms-sv-001"))
                .satisfies(HttpLmsCourseClientTest::assertUnavailable);
    }

    @Test
    void enrollments_elementWithDifferentUserId_throwsUnavailable() throws Exception {
        String body = "[{"
                + "\"lmsUserId\":\"lms-sv-002\","
                + "\"courseId\":\"C-101\","
                + "\"progress\":20,"
                + "\"score\":null,"
                + "\"status\":\"IN_PROGRESS\","
                + "\"enrolledAt\":\"2026-12-10T08:00:00Z\""
                + "}]";
        HttpLmsCourseClient client = startServer(200, body, "lms-test-key");

        assertThatThrownBy(() -> client.enrollments("lms-sv-001"))
                .satisfies(HttpLmsCourseClientTest::assertUnavailable);
    }

    @Test
    void invalidJsonOrObjectInsteadOfArray_throwsUnavailable() throws Exception {
        HttpLmsCourseClient invalidJsonCourses = startServer(200, "not-valid-json", "lms-test-key");
        assertThatThrownBy(invalidJsonCourses::courses)
                .satisfies(HttpLmsCourseClientTest::assertUnavailable);

        server.stop(0);
        HttpLmsCourseClient invalidJsonEnrollments = startServer(200, "<<<html>>>", "lms-test-key");
        assertThatThrownBy(() -> invalidJsonEnrollments.enrollments("lms-sv-001"))
                .satisfies(HttpLmsCourseClientTest::assertUnavailable);

        server.stop(0);
        HttpLmsCourseClient objectForCourses = startServer(200, "{\"items\":[]}", "lms-test-key");
        assertThatThrownBy(objectForCourses::courses)
                .satisfies(HttpLmsCourseClientTest::assertUnavailable);

        server.stop(0);
        HttpLmsCourseClient objectForEnrollments = startServer(200, "{\"items\":[]}", "lms-test-key");
        assertThatThrownBy(() -> objectForEnrollments.enrollments("lms-sv-001"))
                .satisfies(HttpLmsCourseClientTest::assertUnavailable);

        server.stop(0);
        HttpLmsCourseClient emptyBodyClient = startServer(200, "", "lms-test-key");
        assertThatThrownBy(emptyBodyClient::courses)
                .satisfies(HttpLmsCourseClientTest::assertUnavailable);
    }

    @Test
    void timeout_serverExceeds200ms_throwsUnavailable() throws Exception {
        HttpLmsCourseClient client =
                startServer(200, "[]", "lms-test-key", 1200L, Duration.ofMillis(200));

        long startedAt = System.nanoTime();
        assertThatThrownBy(client::courses)
                .satisfies(HttpLmsCourseClientTest::assertUnavailable);
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);

        assertThat(elapsedMs).isLessThan(1000L);
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void blankServiceKey_throwsUnavailableAndSendsNoRequest() throws Exception {
        HttpLmsCourseClient blankKeyClient = startServer(200, "[]", "   \t  ");

        assertThatThrownBy(blankKeyClient::courses)
                .satisfies(HttpLmsCourseClientTest::assertUnavailable);
        assertThatThrownBy(() -> blankKeyClient.enroll("lms-sv-001", "C-101"))
                .satisfies(HttpLmsCourseClientTest::assertUnavailable);
        assertThatThrownBy(() -> blankKeyClient.enrollments("lms-sv-001"))
                .satisfies(HttpLmsCourseClientTest::assertUnavailable);
        assertThat(calls.get()).isZero();

        server.stop(0);
        HttpLmsCourseClient nullKeyClient = startServer(200, "[]", null);
        assertThatThrownBy(nullKeyClient::courses)
                .satisfies(HttpLmsCourseClientTest::assertUnavailable);
        assertThat(calls.get()).isZero();
    }

    @Test
    void blankBaseUrl_throwsUnavailableAndSendsNoRequest() throws Exception {
        startServer(200, "[]", "lms-test-key");

        AppProperties blankUrlProps = new AppProperties();
        blankUrlProps.getLms().setBaseUrl("   ");
        blankUrlProps.getLms().setServiceKey("lms-test-key");
        HttpLmsCourseClient blankUrlClient = new HttpLmsCourseClient(blankUrlProps);

        assertThatThrownBy(blankUrlClient::courses)
                .satisfies(HttpLmsCourseClientTest::assertUnavailable);
        assertThatThrownBy(() -> blankUrlClient.enroll("lms-sv-001", "C-101"))
                .satisfies(HttpLmsCourseClientTest::assertUnavailable);
        assertThatThrownBy(() -> blankUrlClient.enrollments("lms-sv-001"))
                .satisfies(HttpLmsCourseClientTest::assertUnavailable);
        assertThat(calls.get()).isZero();

        AppProperties nullUrlProps = new AppProperties();
        nullUrlProps.getLms().setBaseUrl(null);
        nullUrlProps.getLms().setServiceKey("lms-test-key");
        HttpLmsCourseClient nullUrlClient = new HttpLmsCourseClient(nullUrlProps);

        assertThatThrownBy(nullUrlClient::courses)
                .satisfies(HttpLmsCourseClientTest::assertUnavailable);
        assertThat(calls.get()).isZero();
    }

    @Test
    void noRetryOnServerError500_callsServerExactlyOnce() throws Exception {
        HttpLmsCourseClient coursesClient = startServer(500, "{\"code\":\"INTERNAL_ERROR\"}", "lms-test-key");
        assertThatThrownBy(coursesClient::courses)
                .satisfies(HttpLmsCourseClientTest::assertUnavailable);
        assertThat(calls.get()).isEqualTo(1);

        server.stop(0);
        HttpLmsCourseClient enrollmentsClient = startServer(500, "{\"code\":\"INTERNAL_ERROR\"}", "lms-test-key");
        assertThatThrownBy(() -> enrollmentsClient.enrollments("lms-sv-001"))
                .satisfies(HttpLmsCourseClientTest::assertUnavailable);
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void serviceKeyIsNeverLeakedInLogsOnServerError() throws Exception {
        String secretKey = "ultra-secret-lms-key-987654";
        Logger logger = (Logger) LoggerFactory.getLogger(HttpLmsCourseClient.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            HttpLmsCourseClient client = startServer(
                    500,
                    "{\"code\":\"INTERNAL_ERROR\",\"detail\":\"key=" + secretKey + "\"}",
                    secretKey);

            assertThatThrownBy(client::courses)
                    .satisfies(HttpLmsCourseClientTest::assertUnavailable)
                    .satisfies(ex -> assertThat(ex.getMessage()).doesNotContain(secretKey));
            assertThatThrownBy(() -> client.enroll("lms-sv-001", "C-101"))
                    .satisfies(HttpLmsCourseClientTest::assertUnavailable);
            assertThatThrownBy(() -> client.enrollments("lms-sv-001"))
                    .satisfies(HttpLmsCourseClientTest::assertUnavailable);

            assertThat(appender.list).isNotEmpty();
            for (ILoggingEvent event : appender.list) {
                assertThat(event.getFormattedMessage()).doesNotContain(secretKey);
                assertThat(event.getMessage()).doesNotContain(secretKey);
            }
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }
}
