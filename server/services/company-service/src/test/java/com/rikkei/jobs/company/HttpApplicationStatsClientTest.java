package com.rikkei.jobs.company;

import com.rikkei.jobs.company.client.HttpApplicationStatsClient;
import com.rikkei.jobs.company.config.AppProperties;
import com.rikkei.jobs.company.config.exception.CompanyException;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class HttpApplicationStatsClientTest {
    private HttpServer server;
    @AfterEach void stop() { if (server != null) server.stop(0); }
    private HttpApplicationStatsClient start(int status, String body) throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/applications/stats", exchange -> {
            assertThat(exchange.getRequestHeaders().getFirst("X-Internal-Key")).isEqualTo("test-key");
            assertThat(exchange.getRequestHeaders().getFirst("Authorization")).isEqualTo("Bearer hr");
            var bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        var properties = new AppProperties();
        properties.getRecruitment().setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
        properties.getInternal().setServiceKey("test-key");
        return new HttpApplicationStatsClient(properties);
    }
    @Test void decodesTotalSeparatelyFromActiveStatusCounts() throws Exception {
        var id = UUID.randomUUID();
        var client = start(200, """
            {"items":[{"jobId":"%s","counts":{"SUBMITTED":1},"totalApplications":3,"invitedCount":4,"appliedFromInviteCount":2}]}
            """.formatted(id));
        var row = client.statsFor(List.of(id), "Bearer hr").get(id);
        assertThat(row.totalApplications()).isEqualTo(3);
        assertThat(row.counts()).containsEntry("SUBMITTED", 1L).doesNotContainKey("WITHDRAWN");
        assertThat(row.invitedCount()).isEqualTo(4);
        assertThat(row.appliedFromInviteCount()).isEqualTo(2);
    }
    @Test void upstreamFailureIsUnavailableRatherThanZero() throws Exception {
        var client = start(503, "{}");
        assertThatThrownBy(() -> client.statsFor(List.of(UUID.randomUUID()), "Bearer hr"))
            .isInstanceOf(CompanyException.class);
    }
}
