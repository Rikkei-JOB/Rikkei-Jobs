package com.rikkei.jobs.assessment.client;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rikkei.jobs.assessment.config.ExternalUnavailableException;
import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Kiểm thử ánh xạ lỗi của {@link HttpProfileEvidenceClient}: 4xx -> {@link BadRequestException} (400),
 * còn 5xx / timeout / khoá rỗng -> {@link ExternalUnavailableException} (503). Dùng HttpServer của JDK
 * để không thêm phụ thuộc test.
 */
class HttpProfileEvidenceClientTest {

    private HttpServer server;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    private HttpProfileEvidenceClient clientRespondingWith(int status) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            byte[] body = "{\"code\":\"X\",\"message\":\"stub\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });
        server.start();
        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        return new HttpProfileEvidenceClient(baseUrl, "test-key", "");
    }

    @Test
    void status4xx_throwsBadRequest() throws Exception {
        HttpProfileEvidenceClient client = clientRespondingWith(400);
        assertThatThrownBy(() ->
                        client.pushMentorEvidence(UUID.randomUUID(), "eval:x", List.of(), "Bearer token"))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void status5xx_throwsExternalUnavailable() throws Exception {
        HttpProfileEvidenceClient client = clientRespondingWith(503);
        assertThatThrownBy(() ->
                        client.pushMentorEvidence(UUID.randomUUID(), "eval:x", List.of(), "Bearer token"))
                .isInstanceOf(ExternalUnavailableException.class);
    }

    @Test
    void blankServiceKey_throwsExternalUnavailableWithoutCall() {
        HttpProfileEvidenceClient client = new HttpProfileEvidenceClient("http://127.0.0.1:1", "", "");
        assertThatThrownBy(() ->
                        client.pushMentorEvidence(UUID.randomUUID(), "eval:x", List.of(), "Bearer token"))
                .isInstanceOf(ExternalUnavailableException.class);
    }
}
