package com.rikkei.jobs.gateway;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.*;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("nt08")
class Nt08BrowserSessionTest {
    private final BrowserSessionFilter filter = new BrowserSessionFilter("http://localhost:3000");
    private final String ref = "web-" + UUID.randomUUID();
    private final HttpCookie cookie = new HttpCookie("__Host-rikkei", ref + ".fixture-token");
    private final AtomicReference<HttpHeaders> received = new AtomicReference<>();
    private final WebFilterChain chain = exchange -> {
        received.set(exchange.getRequest().getHeaders());
        return Mono.empty();
    };

    @Test
    void requiresReferenceAndCookieAndStripsCookie() {
        var request = MockServerHttpRequest.get("/api/v1/auth/me").cookie(cookie)
                .header("Authorization", "Bearer " + ref);
        filter.filter(MockServerWebExchange.from(request), chain).block();
        assertThat(received.get().getFirst("Authorization")).isEqualTo("Bearer fixture-token");
        assertThat(received.get().getFirst("Cookie")).isNull();
    }

    @Test
    void cookieAloneNeverAuthenticates() {
        var request = MockServerHttpRequest.get("/api/v1/auth/me").cookie(cookie);
        filter.filter(MockServerWebExchange.from(request), chain).block();
        assertThat(received.get().getFirst("Authorization")).isNull();
    }

    @Test
    void referenceAloneOrStaleTabIsRejected() {
        for (var req : java.util.List.of(MockServerHttpRequest.get("/").header("Authorization", "Bearer " + ref),
                MockServerHttpRequest.get("/").cookie(cookie).header("Authorization", "Bearer web-" + UUID.randomUUID()))) {
            var exchange = MockServerWebExchange.from(req);
            filter.filter(exchange, chain).block();
            assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        }
        assertThat(received.get()).isNull();
    }

    @Test
    void rejectionIsReadableOnlyByTheWebApp() {
        for (var origin : java.util.List.of("http://localhost:3000", "https://evil.example")) {
            var exchange = MockServerWebExchange.from(MockServerHttpRequest.get("http://localhost:8080/api/v1/auth/me")
                    .header("Origin", origin).header("Authorization", "Bearer " + ref));
            filter.filter(exchange, chain).block();
            assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
            boolean web = origin.equals("http://localhost:3000");
            assertThat(exchange.getResponse().getHeaders().getAccessControlAllowOrigin()).isEqualTo(web ? origin : null);
            assertThat(exchange.getResponse().getHeaders().getAccessControlAllowCredentials()).isEqualTo(web);
        }
    }

    @Test
    void refreshAndLogoutReachIdentityEvenAfterAccessExpires() {
        var refresh = new HttpCookie("__Host-rikkei-refresh", ref + ".credential");
        for (String action : java.util.List.of("refresh", "logout")) {
            var exchange = MockServerWebExchange.from(MockServerHttpRequest.post("/api/v1/auth/" + action)
                    .cookie(refresh).header("Authorization", "Bearer " + ref));
            filter.filter(exchange, chain).block();
            assertThat(received.get().getFirst("Cookie")).isEqualTo(refresh.toString());
            assertThat(received.get().getFirst("Authorization")).isEqualTo("Bearer " + ref);
        }
    }
}
