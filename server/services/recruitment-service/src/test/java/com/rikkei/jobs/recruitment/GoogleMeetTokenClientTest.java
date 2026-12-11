package com.rikkei.jobs.recruitment;

import com.rikkei.jobs.recruitment.client.GoogleMeetTokenClient;
import java.time.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GoogleMeetTokenClientTest {
    @Test void credentialsAreAbsentFromDebugAndTransportLogs() throws Exception {
        var logger = (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory.getLogger("org.springframework.web.client.DefaultRestClient");
        var original = logger.getLevel();
        var events = new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
        events.start(); logger.addAppender(events); logger.setLevel(ch.qos.logback.classic.Level.DEBUG);
        var wire = java.util.logging.Logger.getLogger("sun.net.www.protocol.http.HttpURLConnection");
        var oldWireLevel = wire.getLevel();
        var wireOutput = new StringBuilder();
        var handler = new java.util.logging.Handler() {
            public void publish(java.util.logging.LogRecord event) { wireOutput.append(new java.util.logging.SimpleFormatter().format(event)); }
            public void flush() {}
            public void close() {}
        };
        wire.addHandler(handler); wire.setLevel(java.util.logging.Level.FINEST);
        try (var google = new GoogleMeetStub()) {
            var tokens = new GoogleMeetTokenClient(google.client(), "/token", "id", "synthetic-client-secret", "synthetic-refresh", Clock.systemUTC());
            assertEquals("test-access", tokens.accessToken());
            new com.rikkei.jobs.recruitment.client.GoogleMeetApi(google.client()).create("synthetic-bearer");
            String output = events.list.stream().map(ch.qos.logback.classic.spi.ILoggingEvent::getFormattedMessage)
                .collect(java.util.stream.Collectors.joining("\n")) + wireOutput;
            for (String credential : new String[]{"synthetic-client-secret", "synthetic-refresh", "synthetic-bearer"})
                assertFalse(output.contains(credential), "Credential reached diagnostic logs");
        } finally {
            logger.setLevel(original); logger.detachAppender(events); events.stop();
            wire.setLevel(oldWireLevel); wire.removeHandler(handler);
        }
    }
    @Test void cachesAndRefreshesBeforeExpiryWithEncodedForm() throws Exception {
        try (var google = new GoogleMeetStub()) {
            var clock = mock(Clock.class); var now = Instant.parse("2030-01-01T00:00:00Z");
            when(clock.instant()).thenReturn(now);
            var client = new GoogleMeetTokenClient(google.client(), "/token", "client+id", "secret&value", "refresh/token", clock);
            assertEquals("test-access", client.accessToken()); assertEquals("test-access", client.accessToken());
            assertEquals(1, google.tokens.get());
            assertTrue(google.tokenForm.contains("grant_type=refresh_token"));
            assertTrue(google.tokenForm.contains("client_id=client%2Bid"));
            assertTrue(google.tokenForm.contains("client_secret=secret%26value"));
            assertTrue(google.tokenForm.contains("refresh_token=refresh%2Ftoken"));
            when(clock.instant()).thenReturn(now.plusSeconds(3540));
            assertEquals("test-access", client.accessToken()); assertEquals(2, google.tokens.get());
        }
    }
    @Test void concurrentRefreshUsesSingleTokenRequest() throws Exception {
        try (var google = new GoogleMeetStub(); var executor = Executors.newFixedThreadPool(8)) {
            var client = new GoogleMeetTokenClient(google.client(), "/token", "id", "secret", "refresh", Clock.systemUTC());
            var start = new CountDownLatch(1); var futures = new java.util.ArrayList<Future<String>>();
            for (int i = 0; i < 8; i++) futures.add(executor.submit(() -> { start.await(); return client.accessToken(); }));
            start.countDown(); for (var result : futures) assertEquals("test-access", result.get(5, TimeUnit.SECONDS));
            assertEquals(1, google.tokens.get());
        }
    }
    @Test void revokedRefreshTokenDoesNotLeakSecrets() throws Exception {
        try (var google = new GoogleMeetStub()) {
            google.tokenStatus = 400; google.tokenBody = "{\"error\":\"invalid_grant\",\"detail\":\"secret-refresh-value\"}";
            var client = new GoogleMeetTokenClient(google.client(), "/token", "id", "secret", "secret-refresh-value", Clock.systemUTC());
            var failure = assertThrows(RuntimeException.class, client::accessToken);
            assertFalse(failure.toString().contains("secret")); assertNull(failure.getCause()); assertEquals(1, google.tokens.get());
        }
    }
    @Test void rejectsInvalidExpiryAndDoesNotCacheIt() throws Exception {
        try (var google = new GoogleMeetStub()) {
            var client = new GoogleMeetTokenClient(google.client(), "/token", "id", "secret", "refresh", Clock.systemUTC());
            for (String body : new String[]{"{}", "{\"access_token\":\"x\",\"expires_in\":0}", "{\"access_token\":\"x\",\"expires_in\":-1}"}) {
                google.tokenBody = body; assertThrows(RuntimeException.class, client::accessToken);
            }
            assertEquals(3, google.tokens.get());
            google.tokenBody = "{\"access_token\":\"ok\",\"expires_in\":30}";
            assertEquals("ok", client.accessToken()); assertEquals("ok", client.accessToken());
            assertEquals(5, google.tokens.get()); // Short-lived token isn't reused past the safety window.
        }
    }
}
