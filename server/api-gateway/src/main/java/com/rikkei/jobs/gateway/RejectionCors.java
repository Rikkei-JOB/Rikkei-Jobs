package com.rikkei.jobs.gateway;

import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.DefaultCorsProcessor;
import org.springframework.web.server.ServerWebExchange;

/**
 * Route-level CORS does not run when a WebFilter rejects the request. Without these headers the browser hides the
 * status, so the web app reports a lost connection instead of handling 401 or 429.
 */
final class RejectionCors {
    private final CorsConfiguration cors = new CorsConfiguration();
    private final DefaultCorsProcessor processor = new DefaultCorsProcessor();

    RejectionCors(String webOrigin) {
        cors.setAllowedOrigins(List.of(webOrigin));
        cors.setAllowedMethods(List.of("GET", "HEAD", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        cors.setAllowCredentials(true);
        cors.setExposedHeaders(List.of(HttpHeaders.RETRY_AFTER, "X-RateLimit-Limit", "X-RateLimit-Remaining"));
    }

    void apply(ServerWebExchange exchange) {
        if (cors.checkOrigin(exchange.getRequest().getHeaders().getOrigin()) != null) {
            processor.process(cors, exchange);
        }
    }
}
