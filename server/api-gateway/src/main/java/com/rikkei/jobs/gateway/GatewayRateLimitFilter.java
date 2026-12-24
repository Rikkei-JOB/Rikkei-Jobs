package com.rikkei.jobs.gateway;

import io.netty.util.NetUtil;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsUtils;
import org.springframework.web.cors.reactive.DefaultCorsProcessor;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

/** Apply a single quota before browser session handling and route selection. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class GatewayRateLimitFilter implements WebFilter {
    private static final byte[] ERROR = """
            {"code":"RATE_LIMITED","message":"Quá nhiều yêu cầu. Vui lòng thử lại sau."}
            """.getBytes(StandardCharsets.UTF_8);
    private final RequestWindow window;
    private final int limit;
    private final Mono<List<InetAddress>> trusted;
    private final CorsConfiguration cors = new CorsConfiguration();
    private final DefaultCorsProcessor processor = new DefaultCorsProcessor();

    public GatewayRateLimitFilter(
            @Value("${gateway.rate-limit.per-minute}") int limit,
            @Value("${gateway.rate-limit.max-clients}") int maxClients,
            @Value("${gateway.rate-limit.trusted-proxy:}") String proxy,
            @Value("${WEB_BASE_URL:http://localhost:3000}") String webOrigin) {
        this.limit = limit;
        this.window = new RequestWindow(limit, maxClients, System::nanoTime);
        // Docker can replace the proxy. Resolve its configured name off the Netty event loop.
        trusted = proxy.isBlank() ? Mono.just(List.of()) :
                Mono.fromCallable(() -> Arrays.asList(InetAddress.getAllByName(proxy.trim())))
                        .subscribeOn(Schedulers.boundedElastic())
                        .timeout(Duration.ofSeconds(2))
                        .onErrorReturn(List.of())
                        .cache(Duration.ofSeconds(30));
        cors.setAllowedOrigins(List.of(webOrigin));
        cors.setAllowedMethods(List.of("GET", "HEAD", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        cors.setAllowCredentials(true);
        cors.setExposedHeaders(List.of(HttpHeaders.RETRY_AFTER, "X-RateLimit-Limit", "X-RateLimit-Remaining"));
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String path = request.getPath().value();
        if (CorsUtils.isPreFlightRequest(request) ||
                ((request.getMethod() == HttpMethod.GET || request.getMethod() == HttpMethod.HEAD)
                        && (path.equals("/actuator/health") || path.startsWith("/actuator/health/")))) {
            return chain.filter(exchange);
        }
        return trusted.flatMap(proxies -> {
            var decision = window.acquire(clientIp(request, proxies));
            var response = exchange.getResponse();
            var headers = response.getHeaders();
            headers.set("X-RateLimit-Limit", Integer.toString(limit));
            headers.set("X-RateLimit-Remaining", Integer.toString(decision.remaining()));
            if (decision.allowed()) return chain.filter(exchange);

            // Route-level CORS does not run when the request is rejected here.
            if (cors.checkOrigin(request.getHeaders().getOrigin()) != null) {
                processor.process(cors, exchange);
            }
            response.setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
            headers.set(HttpHeaders.RETRY_AFTER, Long.toString(decision.retrySeconds()));
            headers.setCacheControl("no-store");
            headers.setContentType(MediaType.APPLICATION_JSON);
            return response.writeWith(Mono.just(response.bufferFactory().wrap(ERROR)));
        });
    }

    private static String clientIp(ServerHttpRequest request, List<InetAddress> proxies) {
        var remote = request.getRemoteAddress();
        if (remote == null || remote.getAddress() == null) return "unknown";
        var peer = remote.getAddress();
        var forwarded = request.getHeaders().get("X-Forwarded-For");
        if (proxies.contains(peer) && forwarded != null && !forwarded.isEmpty()) {
            // One edge proxy appends or replaces the last hop. Do not resolve user input as DNS.
            String last = forwarded.getLast();
            String address = last.substring(last.lastIndexOf(',') + 1).trim();
            InetAddress client = NetUtil.createInetAddressFromIpAddressString(address);
            if (client != null) return client.getHostAddress();
        }
        return peer.getHostAddress();
    }
}
