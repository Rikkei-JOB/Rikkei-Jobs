package com.rikkei.jobs.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.http.*;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;
import static org.junit.jupiter.api.Assertions.*;

class GoogleNonceFilterTest {
    @Test void onlyForwardsValidNonceToGoogleLogin() {
        String nonce = "a".repeat(32);
        verify(HttpMethod.POST, "/api/v1/auth/google", nonce, "__Host-rj-google=" + nonce);
        verify(HttpMethod.GET, "/api/v1/auth/google", nonce, null);
        verify(HttpMethod.POST, "/api/v1/auth/google", "broken", null);
        verify(HttpMethod.POST, "/api/v1/auth/login", nonce, null);
    }
    void verify(HttpMethod method, String path, String nonce, String expected) {
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.method(method, path)
                .cookie(new HttpCookie("__Host-rikkei", "session"), new HttpCookie("__Host-rj-google", nonce)));
        new BrowserSessionFilter("http://localhost:3000").filter(exchange, outgoing -> {
            assertEquals(expected, outgoing.getRequest().getHeaders().getFirst(HttpHeaders.COOKIE));
            assertNull(outgoing.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION));
            return Mono.empty();
        }).block();
    }
}
