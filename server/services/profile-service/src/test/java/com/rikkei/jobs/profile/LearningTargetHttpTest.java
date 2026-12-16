package com.rikkei.jobs.profile;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.profile.client.HttpLearningTargetClient;
import com.rikkei.jobs.profile.client.LearningTargetClient.LearningTarget;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class LearningTargetHttpTest {
  HttpServer server;
  boolean serverRunning;
  int status = 200;
  String response = "{}";
  String receivedMethod;
  String receivedPath;
  String receivedKey;
  final AtomicInteger requestCount = new AtomicInteger();

  @BeforeEach
  void start() throws Exception {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/",
        e -> {
          requestCount.incrementAndGet();
          receivedMethod = e.getRequestMethod();
          receivedPath = e.getRequestURI().toString();
          receivedKey = e.getRequestHeaders().getFirst("X-Internal-Key");
          byte[] body =
              response == null ? new byte[0] : response.getBytes(StandardCharsets.UTF_8);
          e.getResponseHeaders().set("Content-Type", "application/json");
          if (body.length == 0) {
            e.sendResponseHeaders(status, -1);
            e.close();
          } else {
            e.sendResponseHeaders(status, body.length);
            try (var out = e.getResponseBody()) {
              out.write(body);
            }
          }
        });
    server.start();
    serverRunning = true;
  }

  @AfterEach
  void stop() {
    stopServer();
  }

  void stopServer() {
    if (serverRunning && server != null) {
      server.stop(0);
      serverRunning = false;
    }
  }

  String baseUrl() {
    return "http://127.0.0.1:" + server.getAddress().getPort();
  }

  HttpLearningTargetClient client() {
    return new HttpLearningTargetClient(baseUrl(), "test-key");
  }

  @Test
  void find_positionWithFullData_returnsTargetAndSendsExpectedPathAndHeader() {
    UUID userId = UUID.randomUUID();
    UUID skill1 = UUID.randomUUID();
    UUID skill2 = UUID.randomUUID();
    response =
        """
        {"targetType":"POSITION","targetName":"Java Backend","skillIds":["%s","%s"]}"""
            .formatted(skill1, skill2);

    var result = client().find(userId);

    assertThat(result)
        .contains(new LearningTarget("POSITION", "Java Backend", List.of(skill1, skill2)));
    assertThat(receivedMethod).isEqualTo("GET");
    assertThat(receivedPath).isEqualTo("/internal/users/" + userId + "/target-skills");
    assertThat(receivedKey).isEqualTo("test-key");
  }

  @Test
  void find_nullTargetType_returnsPresentWithNullTypeAndEmptySkills() {
    response = """
        {"targetType":null,"targetName":null,"skillIds":[]}""";

    var result = client().find(UUID.randomUUID());

    assertThat(result).isPresent();
    assertThat(result.get().targetType()).isNull();
    assertThat(result.get().targetName()).isNull();
    assertThat(result.get().skillIds()).isEmpty();
  }

  @Test
  void find_jobTarget_returnsPresentWithJobType() {
    response = """
        {"targetType":"JOB","targetName":null,"skillIds":[]}""";

    var result = client().find(UUID.randomUUID());

    assertThat(result).contains(new LearningTarget("JOB", null, List.of()));
  }

  @Test
  void find_errorHttpStatuses_returnsEmpty() {
    response = """
        {"code":"ERR","message":"Lỗi phía learning-service"}""";

    status = 500;
    assertThat(client().find(UUID.randomUUID())).isEmpty();

    status = 401;
    assertThat(client().find(UUID.randomUUID())).isEmpty();

    status = 404;
    assertThat(client().find(UUID.randomUUID())).isEmpty();
  }

  @Test
  void find_malformedOrNullJsonBody_returnsEmpty() {
    response = "{\"targetType\":";
    assertThat(client().find(UUID.randomUUID())).isEmpty();

    response =
        """
        {"targetType":"POSITION","targetName":"Java Backend","skillIds":["khong-phai-uuid"]}""";
    assertThat(client().find(UUID.randomUUID())).isEmpty();

    response = "null";
    assertThat(client().find(UUID.randomUUID())).isEmpty();

    response = "";
    assertThat(client().find(UUID.randomUUID())).isEmpty();
  }

  @Test
  void find_unknownTargetType_returnsEmpty() {
    response = """
        {"targetType":"OTHER","targetName":"Java Backend","skillIds":[]}""";

    assertThat(client().find(UUID.randomUUID())).isEmpty();
  }

  @Test
  void find_nullSkillIdsOrNullSkillElement_returnsEmpty() {
    response = """
        {"targetType":null,"targetName":null,"skillIds":null}""";
    assertThat(client().find(UUID.randomUUID())).isEmpty();

    response = """
        {"targetType":"POSITION","targetName":"Java Backend","skillIds":[null]}""";
    assertThat(client().find(UUID.randomUUID())).isEmpty();
  }

  @Test
  void find_positionMissingOrBlankTargetName_returnsEmpty() {
    response = """
        {"targetType":"POSITION","targetName":null,"skillIds":[]}""";
    assertThat(client().find(UUID.randomUUID())).isEmpty();

    response = """
        {"targetType":"POSITION","targetName":"","skillIds":[]}""";
    assertThat(client().find(UUID.randomUUID())).isEmpty();

    response = """
        {"targetType":"POSITION","targetName":"   ","skillIds":[]}""";
    assertThat(client().find(UUID.randomUUID())).isEmpty();
  }

  @Test
  void find_blankKey_returnsEmptyWithoutSendingRequest() {
    response = """
        {"targetType":null,"targetName":null,"skillIds":[]}""";

    var emptyKeyClient = new HttpLearningTargetClient(baseUrl(), "");
    assertThat(emptyKeyClient.find(UUID.randomUUID())).isEmpty();

    var blankKeyClient = new HttpLearningTargetClient(baseUrl(), "   ");
    assertThat(blankKeyClient.find(UUID.randomUUID())).isEmpty();

    assertThat(requestCount.get()).isZero();
  }

  @Test
  void find_serverClosedBeforeCall_returnsEmpty() {
    String url = baseUrl();
    stopServer();

    var result = new HttpLearningTargetClient(url, "test-key").find(UUID.randomUUID());

    assertThat(result).isEmpty();
  }
}
