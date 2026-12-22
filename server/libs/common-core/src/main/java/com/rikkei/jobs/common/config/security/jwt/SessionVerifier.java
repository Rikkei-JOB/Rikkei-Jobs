package com.rikkei.jobs.common.config.security.jwt;

import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.http.HttpClient;
import java.time.Duration;

/** Recheck revocation after local JWT validation. Never cache a positive result. */
@FunctionalInterface
public interface SessionVerifier {
    int status(String token);

    static SessionVerifier identity(String baseUrl) {
        var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(3));
        var client = RestClient.builder().requestFactory(factory).baseUrl(baseUrl).build();
        return token -> {
            try {
                return client.get().uri("/auth/session/status")
                        .headers(h -> h.setBearerAuth(token))
                        .exchange((req, res) -> switch (res.getStatusCode().value()) {
                            case 204 -> 204;
                            case 401, 403 -> 401;
                            default -> 503;
                        });
            } catch (RestClientException ex) {
                return 503;
            }
        };
    }
}
