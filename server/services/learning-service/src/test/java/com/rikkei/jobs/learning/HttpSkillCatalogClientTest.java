package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;

import com.rikkei.jobs.learning.client.CatalogSkill;
import com.rikkei.jobs.learning.client.HttpSkillCatalogClient;
import com.rikkei.jobs.learning.config.AppProperties;
import com.rikkei.jobs.learning.exception.LearningErrorCode;
import com.rikkei.jobs.learning.exception.LearningException;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class HttpSkillCatalogClientTest {

    private static final String MESSAGE =
            "Không lấy được danh mục kỹ năng, vui lòng thử lại.";

    private HttpServer server;
    private final AtomicInteger calls = new AtomicInteger();
    private final AtomicReference<String> method = new AtomicReference<>();
    private final AtomicReference<String> path = new AtomicReference<>();
    private final AtomicBoolean hasAuthorization = new AtomicBoolean();
    private final AtomicBoolean hasInternalKey = new AtomicBoolean();
    private final AtomicReference<String> authorization = new AtomicReference<>();
    private final AtomicReference<String> internalKey = new AtomicReference<>();

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    private HttpSkillCatalogClient startServer(
            int status, String body, long delayMs, Duration timeout) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            calls.incrementAndGet();
            method.set(exchange.getRequestMethod());
            path.set(exchange.getRequestURI().getPath());
            hasAuthorization.set(exchange.getRequestHeaders().containsKey("Authorization"));
            hasInternalKey.set(exchange.getRequestHeaders().containsKey("X-Internal-Key"));
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            internalKey.set(exchange.getRequestHeaders().getFirst("X-Internal-Key"));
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
        props.getProfile().setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
        props.getInternal().setServiceKey("internal-secret-key");
        return timeout == null
                ? new HttpSkillCatalogClient(props)
                : new HttpSkillCatalogClient(props, timeout);
    }

    private HttpSkillCatalogClient startServer(int status, String body) throws IOException {
        return startServer(status, body, 0L, null);
    }

    private static void assertUnavailable(Throwable throwable) {
        assertThat(throwable).isInstanceOfSatisfying(LearningException.class, ex -> {
            assertThat(ex.getCode()).isEqualTo(LearningErrorCode.EXTERNAL_UNAVAILABLE);
            assertThat(ex.getMessage()).isEqualTo(MESSAGE);
        });
    }

    @Test
    void requestsSkillsWithoutCredentialsAndParsesCatalog() throws Exception {
        UUID firstId = UUID.fromString("00000000-0000-0000-0001-000000000002");
        UUID secondId = UUID.fromString("00000000-0000-0000-0001-000000000001");
        String body = "["
                + "{\"id\":\"" + firstId + "\",\"code\":\"OOP\",\"name\":\"Lập trình hướng đối tượng\",\"group\":\"BACKEND\"},"
                + "{\"id\":\"" + secondId + "\",\"code\":\"JAVA\",\"name\":\"Java\",\"group\":\"BACKEND\"}"
                + "]";
        HttpSkillCatalogClient client = startServer(200, body);

        Map<UUID, CatalogSkill> catalog = client.catalog();

        assertThat(calls.get()).isEqualTo(1);
        assertThat(method.get()).isEqualTo("GET");
        assertThat(path.get()).isEqualTo("/skills");
        assertThat(hasAuthorization.get()).isFalse();
        assertThat(authorization.get()).isNull();
        assertThat(hasInternalKey.get()).isFalse();
        assertThat(internalKey.get()).isNull();
        assertThat(catalog).containsExactly(
                entry(firstId, new CatalogSkill(firstId, "OOP", "Lập trình hướng đối tượng")),
                entry(secondId, new CatalogSkill(secondId, "JAVA", "Java")));
    }

    @Test
    void blankNameFallsBackToCode() throws Exception {
        UUID whitespaceNameId = UUID.randomUUID();
        UUID emptyNameId = UUID.randomUUID();
        UUID missingNameId = UUID.randomUUID();
        UUID missingCodeId = UUID.randomUUID();
        String body = "["
                + "{\"id\":\"" + whitespaceNameId + "\",\"code\":\"JAVA\",\"name\":\"   \",\"group\":\"BACKEND\"},"
                + "{\"id\":\"" + emptyNameId + "\",\"code\":\"SQL\",\"name\":\"\",\"group\":\"DATA\"},"
                + "{\"id\":\"" + missingNameId + "\",\"code\":\"GIT\",\"group\":\"TOOL\"},"
                + "{\"id\":\"" + missingCodeId + "\",\"group\":\"OTHER\"}"
                + "]";
        HttpSkillCatalogClient client = startServer(200, body);

        Map<UUID, CatalogSkill> catalog = client.catalog();

        assertThat(catalog).containsExactly(
                entry(whitespaceNameId, new CatalogSkill(whitespaceNameId, "JAVA", "JAVA")),
                entry(emptyNameId, new CatalogSkill(emptyNameId, "SQL", "SQL")),
                entry(missingNameId, new CatalogSkill(missingNameId, "GIT", "GIT")),
                entry(missingCodeId, new CatalogSkill(missingCodeId, "", "")));
    }

    @Test
    void emptyArrayReturnsEmptyMap() throws Exception {
        HttpSkillCatalogClient client = startServer(200, "[]");

        Map<UUID, CatalogSkill> catalog = client.catalog();

        assertThat(catalog).isEmpty();
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void serverErrorIsUnavailable() throws Exception {
        HttpSkillCatalogClient client = startServer(500, "{\"code\":\"INTERNAL_ERROR\"}");

        assertThatThrownBy(client::catalog)
                .satisfies(HttpSkillCatalogClientTest::assertUnavailable);
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void notFoundIsUnavailable() throws Exception {
        HttpSkillCatalogClient client = startServer(404, "{\"code\":\"NOT_FOUND\"}");

        assertThatThrownBy(client::catalog)
                .satisfies(HttpSkillCatalogClientTest::assertUnavailable);
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void bodyNotArrayIsUnavailable() throws Exception {
        HttpSkillCatalogClient objectBodyClient = startServer(200, "{\"items\":[]}");

        assertThatThrownBy(objectBodyClient::catalog)
                .satisfies(HttpSkillCatalogClientTest::assertUnavailable);

        server.stop(0);
        HttpSkillCatalogClient emptyBodyClient = startServer(200, "");

        assertThatThrownBy(emptyBodyClient::catalog)
                .satisfies(HttpSkillCatalogClientTest::assertUnavailable);
    }

    @Test
    void idNotUuidIsUnavailable() throws Exception {
        UUID validId = UUID.randomUUID();
        String invalidUuidBody = "["
                + "{\"id\":\"" + validId + "\",\"code\":\"JAVA\",\"name\":\"Java\"},"
                + "{\"id\":\"not-a-uuid\",\"code\":\"SQL\",\"name\":\"SQL\"}"
                + "]";
        HttpSkillCatalogClient invalidClient = startServer(200, invalidUuidBody);

        assertThatThrownBy(invalidClient::catalog)
                .satisfies(HttpSkillCatalogClientTest::assertUnavailable);

        server.stop(0);
        HttpSkillCatalogClient missingIdClient = startServer(200, "[{\"code\":\"JAVA\",\"name\":\"Java\"}]");

        assertThatThrownBy(missingIdClient::catalog)
                .satisfies(HttpSkillCatalogClientTest::assertUnavailable);

        server.stop(0);
        HttpSkillCatalogClient shortUuidClient =
                startServer(200, "[{\"id\":\"1-2-3-4-5\",\"code\":\"JAVA\",\"name\":\"Java\"}]");

        assertThatThrownBy(shortUuidClient::catalog)
                .satisfies(HttpSkillCatalogClientTest::assertUnavailable);
    }

    @Test
    void timeoutIsUnavailable() throws Exception {
        HttpSkillCatalogClient client =
                startServer(200, "[]", 1500L, Duration.ofMillis(300));

        long startedAt = System.nanoTime();
        assertThatThrownBy(client::catalog)
                .satisfies(HttpSkillCatalogClientTest::assertUnavailable);
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);

        assertThat(elapsedMs).isLessThan(1200L);
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void connectionRefusedIsUnavailable() throws Exception {
        HttpSkillCatalogClient client = startServer(200, "[]");
        server.stop(0);

        assertThatThrownBy(client::catalog)
                .satisfies(HttpSkillCatalogClientTest::assertUnavailable);
    }
}
