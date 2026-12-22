package com.rikkei.jobs.recruitment;

import com.rikkei.jobs.recruitment.client.HttpJobOfferLocationClient;
import com.rikkei.jobs.recruitment.config.RecruitmentDependencyException;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import static org.junit.jupiter.api.Assertions.*;

class HttpJobOfferLocationClientTest {
    @Test void sendsScopedRequestAndInternalKeyAndMapsProviderFailure() throws Exception {
        var job = UUID.randomUUID(); var company = UUID.randomUUID(); var branch = UUID.randomUUID();
        var responseStatus = new AtomicInteger(200);
        var uri = new java.util.concurrent.atomic.AtomicReference<String>();
        var key = new java.util.concurrent.atomic.AtomicReference<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/jobs/", exchange -> {
            uri.set(exchange.getRequestURI().toString()); key.set(exchange.getRequestHeaders().getFirst("X-Internal-Key"));
            var body = ("{\"jobId\":\"" + job + "\",\"companyId\":\"" + company + "\",\"defaultBranchId\":\"" + branch
                + "\",\"branches\":[{\"id\":\"" + branch + "\",\"name\":\"Branch\",\"address\":\"123\","
                + "\"provinceCode\":\"HA_NOI\",\"city\":\"Hà Nội\"}]}").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(responseStatus.get(), body.length);
            exchange.getResponseBody().write(body); exchange.close();
        });
        server.start();
        try {
            var client = new HttpJobOfferLocationClient(RestClient.builder(), "http://127.0.0.1:" + server.getAddress().getPort(), "test-key");
            assertEquals(branch, client.getBranches(job, company).defaultBranchId());
            assertEquals("/internal/jobs/" + job + "/offer-branches?companyId=" + company, uri.get());
            assertEquals("test-key", key.get());
            responseStatus.set(503);
            assertEquals(503, assertThrows(RecruitmentDependencyException.class, () -> client.getBranches(job, company)).getStatus());
            var unconfigured = new HttpJobOfferLocationClient(RestClient.builder(), "http://127.0.0.1:" + server.getAddress().getPort(), "");
            assertEquals("DEPENDENCY_NOT_CONFIGURED", assertThrows(RecruitmentDependencyException.class, () -> unconfigured.getBranches(job, company)).getCode());
        } finally { server.stop(0); }
    }
}
