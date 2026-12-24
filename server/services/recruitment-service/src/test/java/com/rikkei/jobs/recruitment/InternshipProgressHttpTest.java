package com.rikkei.jobs.recruitment;

import static org.assertj.core.api.Assertions.*;

import com.rikkei.jobs.recruitment.client.HttpInternshipProgressClient;
import com.rikkei.jobs.recruitment.config.RecruitmentDependencyException;
import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.web.client.RestClient;

class InternshipProgressHttpTest {
  HttpServer server;
  String response;

  @BeforeEach
  void start() throws Exception {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/internal/internships/detail",
        e -> {
          e.getRequestBody().readAllBytes();
          byte[] body = response.getBytes(StandardCharsets.UTF_8);
          e.getResponseHeaders().set("Content-Type", "application/json");
          e.sendResponseHeaders(200, body.length);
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

  HttpInternshipProgressClient client() {
    return new HttpInternshipProgressClient(
        RestClient.builder(), "http://127.0.0.1:" + server.getAddress().getPort(), "test-key");
  }

  @Test
  void explicitJsonNullMeansNotSynced() {
    response = "{\"available\":false,\"detail\":null}";
    var result = client().detail(UUID.randomUUID(), "PM-A", 1, 20);
    assertThat(result.available()).isFalse();
    assertThat(result.detail()).isNull();
  }

  @Test
  void rejectsMissingOrNonBooleanAvailability() {
    for (String body :
        List.of("{}", "{\"available\":null}", "{\"available\":\"false\",\"detail\":null}")) {
      response = body;
      assertThatThrownBy(() -> client().detail(UUID.randomUUID(), "PM-A", 1, 20))
          .isInstanceOf(RecruitmentDependencyException.class);
    }
  }

  @Test
  void rejectsMismatchedPeriodAndAcceptsCorrectPeriod() {
    response = "{\"available\":true,\"detail\":{\"batchId\":\"OTHER\"}}";
    assertThatThrownBy(() -> client().detail(UUID.randomUUID(), "PM-A", 1, 20))
        .isInstanceOf(RecruitmentDependencyException.class);
    response = "{\"available\":true,\"detail\":{\"batchId\":\"PM-A\"}}";
    assertThat(client().detail(UUID.randomUUID(), "PM-A", 1, 20).available()).isTrue();
  }
}
