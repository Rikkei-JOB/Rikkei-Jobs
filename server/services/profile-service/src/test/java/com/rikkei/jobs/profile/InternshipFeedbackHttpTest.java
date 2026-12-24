package com.rikkei.jobs.profile;

import static org.assertj.core.api.Assertions.*;

import com.rikkei.jobs.profile.client.HttpInternshipFeedbackClient;
import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.*;

class InternshipFeedbackHttpTest {
  HttpServer server;
  int status = 200;
  String response;
  String receivedKey, receivedBody;

  @BeforeEach
  void start() throws Exception {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/internal/internships/feedback",
        e -> {
          receivedKey = e.getRequestHeaders().getFirst("X-Internal-Key");
          receivedBody = new String(e.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
          byte[] body = response.getBytes(StandardCharsets.UTF_8);
          e.getResponseHeaders().set("Content-Type", "application/json");
          e.sendResponseHeaders(status, body.length);
          try (var out = e.getResponseBody()) {
            out.write(body);
          }
        });
    server.start();
  }

  @AfterEach
  void stop() {
    server.stop(0);
  }

  HttpInternshipFeedbackClient client() {
    return new HttpInternshipFeedbackClient(
        "http://127.0.0.1:" + server.getAddress().getPort(), "test-key");
  }

  @Test
  void preservesMappedEmptyAndUnlinkedOverRealHttp() {
    UUID user = UUID.randomUUID();
    response = "{\"status\":\"UNLINKED\",\"items\":[]}";
    assertThat(client().lookup(user, "PM-A").status()).isEqualTo("UNLINKED");
    assertThat(receivedKey).isEqualTo("test-key");
    assertThat(receivedBody).contains(user.toString(), "PM-A");
    response = "{\"status\":\"AVAILABLE\",\"items\":[]}";
    assertThat(client().lookup(user, "PM-A").status()).isEqualTo("AVAILABLE");
  }

  @Test
  void upstreamFailureAndMalformedResponseStayUnavailable() {
    response = "{}";
    assertThat(client().lookup(UUID.randomUUID(), "PM-A").status()).isEqualTo("UNAVAILABLE");
    response = "{\"status\":null,\"items\":[]}";
    assertThat(client().lookup(UUID.randomUUID(), "PM-A").status()).isEqualTo("UNAVAILABLE");
    response = "{\"status\":\"AVAILABLE\",\"items\":[null]}";
    assertThat(client().lookup(UUID.randomUUID(), "PM-A").status()).isEqualTo("UNAVAILABLE");
    status = 503;
    response = "{}";
    assertThat(client().lookup(UUID.randomUUID(), "PM-A").status()).isEqualTo("UNAVAILABLE");
  }
}
