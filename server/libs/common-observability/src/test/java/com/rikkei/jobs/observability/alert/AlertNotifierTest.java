package com.rikkei.jobs.observability.alert;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** NT-09: tin cảnh báo có đường dẫn và thời điểm, đi đúng kênh, lỗi trùng được gộp. */
class AlertNotifierTest {

    HttpServer server;
    final List<String> received = new CopyOnWriteArrayList<>();
    final List<String> paths = new CopyOnWriteArrayList<>();
    String base;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            paths.add(exchange.getRequestURI().getPath());
            received.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        server.start();
        base = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private AlertNotifier notifier(AlertProperties props, Clock clock) {
        return new AlertNotifier(props, "identity-service", HttpClient.newHttpClient(), clock, base);
    }

    private static AlertEvent event(String path, int status, Instant at) {
        return new AlertEvent("POST", path, status, at, "IllegalStateException: hỏng \"DB\"", "trace-1");
    }

    private void awaitReceived(int count) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (received.size() < count && System.nanoTime() < deadline) {
            Thread.sleep(20);
        }
    }

    @Test
    void sendsDiscordAndTelegramWithPathTimeAndError() throws Exception {
        AlertProperties props = new AlertProperties();
        props.setDiscordWebhookUrl(base + "/discord-hook");
        props.setTelegramBotToken("123:abc");
        props.setTelegramChatId("-100200");
        props.setEnvironment("production");
        Instant at = Instant.parse("2026-12-10T03:04:05Z");

        boolean sent = notifier(props, Clock.fixed(at, ZoneOffset.UTC)).notify(event("/admin/ops/alert-test", 500, at));
        awaitReceived(2);

        assertThat(sent).isTrue();
        assertThat(paths).containsExactlyInAnyOrder("/discord-hook", "/bot123:abc/sendMessage");
        String discord = received.get(paths.indexOf("/discord-hook"));
        assertThat(discord).startsWith("{\"content\":\"")
                .contains("Lỗi 500 ở identity-service (production)")
                .contains("POST /admin/ops/alert-test")
                .contains("Thời điểm: 10/12/2026 10:04:05 (Asia/Ho_Chi_Minh)")
                .contains("hỏng \\\"DB\\\"")
                .contains("Trace: trace-1");
        String telegram = received.get(paths.indexOf("/bot123:abc/sendMessage"));
        assertThat(telegram).contains("\"chat_id\":\"-100200\"").contains("POST /admin/ops/alert-test");
    }

    @Test
    void sameErrorWithinWindowIsMergedIntoNextAlert() throws Exception {
        AlertProperties props = new AlertProperties();
        props.setDiscordWebhookUrl(base + "/hook");
        MutableClock clock = new MutableClock(Instant.parse("2026-12-10T03:00:00Z"));
        AlertNotifier notifier = notifier(props, clock);

        assertThat(notifier.notify(event("/jobs/{jobId}", 500, clock.instant()))).isTrue();
        clock.advance(Duration.ofSeconds(10));
        assertThat(notifier.notify(event("/jobs/{jobId}", 500, clock.instant()))).isFalse();
        assertThat(notifier.notify(event("/jobs/{jobId}", 500, clock.instant()))).isFalse();
        // Khác đường dẫn: báo ngay.
        assertThat(notifier.notify(event("/applications", 500, clock.instant()))).isTrue();
        clock.advance(Duration.ofSeconds(60));
        assertThat(notifier.notify(event("/jobs/{jobId}", 500, clock.instant()))).isTrue();
        awaitReceived(3);

        // Gửi bất đồng bộ nên thứ tự nhận không cố định.
        assertThat(received).hasSize(3);
        assertThat(received).filteredOn(body -> body.contains("(+2 lần tương tự đã gộp trong 60 giây trước)"))
                .hasSize(1)
                .allMatch(body -> body.contains("/jobs/{jobId}"));
    }

    @Test
    void nothingIsSentWithoutChannelOrBelow500() {
        AlertProperties none = new AlertProperties();
        assertThat(notifier(none, Clock.systemUTC()).notify(event("/x", 500, Instant.now()))).isFalse();

        AlertProperties discord = new AlertProperties();
        discord.setDiscordWebhookUrl(base + "/hook");
        assertThat(notifier(discord, Clock.systemUTC()).notify(event("/x", 404, Instant.now()))).isFalse();

        discord.setEnabled(false);
        assertThat(notifier(discord, Clock.systemUTC()).notify(event("/x", 500, Instant.now()))).isFalse();
        assertThat(received).isEmpty();
    }

    @Test
    void jsonEscapesControlCharacters() {
        assertThat(AlertNotifier.json("a\"b\\c\nd\u0001")).isEqualTo("\"a\\\"b\\\\c\\nd\\u0001\"");
    }

    static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
