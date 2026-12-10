package com.rikkei.jobs.recruitment;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.web.client.RestClient;

// Real HTTP boundary, fake Google only. Never sends credentials outside loopback.
final class GoogleMeetStub implements AutoCloseable {
    final HttpServer server;
    final ExecutorService executor = Executors.newCachedThreadPool();
    final AtomicInteger tokens = new AtomicInteger(), spaces = new AtomicInteger();
    volatile int tokenStatus = 200, spaceStatus = 200;
    volatile String tokenBody = "{\"access_token\":\"test-access\",\"expires_in\":3600,\"token_type\":\"Bearer\"}";
    volatile String spaceBody = "{\"name\":\"spaces/test-space\",\"meetingUri\":\"https://meet.google.com/abc-defg-hij\"}";
    volatile String tokenForm, authorization, spaceRequest;
    volatile java.util.function.Function<String,String> tokenResponder;
    volatile Runnable beforeSpace = () -> {};
    volatile Runnable afterSpaceHeaders = () -> {};
    volatile boolean dropSpaceResponse;
    GoogleMeetStub() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(executor);
        server.createContext("/token", e -> {
            tokens.incrementAndGet();
            tokenForm = new String(e.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            byte[] body = (tokenResponder==null?tokenBody:tokenResponder.apply(tokenForm)).getBytes(StandardCharsets.UTF_8);
            e.getResponseHeaders().add("Content-Type", "application/json");
            e.sendResponseHeaders(tokenStatus, body.length); e.getResponseBody().write(body); e.close();
        });
        server.createContext("/v2/spaces", e -> {
            spaces.incrementAndGet();
            authorization = e.getRequestHeaders().getFirst("Authorization");
            spaceRequest = new String(e.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            beforeSpace.run();
            if (dropSpaceResponse) { e.close(); return; }
            byte[] body = spaceBody.getBytes(StandardCharsets.UTF_8);
            try {
                e.getResponseHeaders().add("Content-Type", "application/json");
                e.sendResponseHeaders(spaceStatus, body.length); afterSpaceHeaders.run(); e.getResponseBody().write(body);
            } finally { e.close(); }
        });
        server.start();
    }
    RestClient client() { return client(1000); }
    RestClient client(int timeout) {
        return com.rikkei.jobs.recruitment.config.MeetProviderConfiguration.googleHttpClient(
            RestClient.builder(), "http://127.0.0.1:" + server.getAddress().getPort(), timeout, timeout);
    }
    public void close() { server.stop(0); executor.shutdownNow(); }
}
