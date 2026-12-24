package com.rikkei.jobs.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "gateway.rate-limit.per-minute=2", "gateway.rate-limit.trusted-proxy=",
        "WEB_BASE_URL=https://jobs.example", "logging.level.root=WARN"
})
class GatewayRateLimitIntegrationTest {
    @LocalServerPort int port;

    @Test
    void sharedAcrossRoutesBeforeAuthenticationAndStillAllowsHealthAndPreflight() {
        WebTestClient client = WebTestClient.bindToServer().baseUrl("http://127.0.0.1:" + port).build();
        client.get().uri("/api/v1/unknown").exchange().expectStatus().isNotFound()
                .expectHeader().valueEquals("X-RateLimit-Remaining", "1");
        client.get().uri("/api/v1/auth/me").header("Authorization", "Bearer web-missing")
                .exchange().expectStatus().isUnauthorized().expectHeader().valueEquals("X-RateLimit-Remaining", "0");
        client.post().uri("/api/v1/auth/login").header("Origin", "https://jobs.example")
                .exchange().expectStatus().isEqualTo(429)
                .expectHeader().valueEquals("Access-Control-Allow-Origin", "https://jobs.example")
                .expectHeader().valueEquals("X-RateLimit-Limit", "2")
                .expectHeader().valueEquals("X-RateLimit-Remaining", "0")
                .expectHeader().valueMatches("Retry-After", "[1-9][0-9]?")
                .expectBody().jsonPath("$.code").isEqualTo("RATE_LIMITED");
        client.get().uri("/api/v1/public/jobs").exchange().expectStatus().isEqualTo(429);
        client.get().uri("/api/docs").exchange().expectStatus().isEqualTo(429);
        client.get().uri("/actuator/health").exchange().expectStatus().isOk();
        client.options().uri("/api/v1/auth/login").header("Origin", "https://jobs.example")
                .header("Access-Control-Request-Method", "POST").exchange().expectStatus().is2xxSuccessful();
    }
}
