package com.rikkei.jobs.gateway;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.server.*;
import reactor.core.publisher.Mono;

/** A cookie alone must never authorize a request, even on same-site navigations. */
@Component
public class BrowserSessionFilter implements WebFilter {
    private static final String COOKIE = "__Host-rikkei";
    private final RejectionCors cors;

    public BrowserSessionFilter(@Value("${WEB_BASE_URL:http://localhost:3000}") String webOrigin) {
        cors = new RejectionCors(webOrigin);
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        var request = exchange.getRequest();
        var auth = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        var cookie = request.getCookies().getFirst(COOKIE);
        var builder = request.mutate().headers(h -> h.remove(HttpHeaders.COOKIE));
        if (HttpMethod.POST.equals(request.getMethod()) && "/api/v1/auth/google".equals(request.getPath().value())) {
            var nonce = request.getCookies().getFirst("__Host-rj-google");
            if (nonce != null && nonce.getValue().matches("[0-9a-f]{32}")) {
                builder.headers(h -> h.set(HttpHeaders.COOKIE, "__Host-rj-google=" + nonce.getValue()));
            }
        }
        if (auth != null && (auth.startsWith("Bearer web-") || auth.startsWith("Bearer api-"))) {
            String reference = auth.substring(7);
            String path = request.getPath().value();
            boolean post = HttpMethod.POST.equals(request.getMethod());
            boolean refresh = post && path.equals("/api/v1/auth/refresh");
            boolean logout = post && path.equals("/api/v1/auth/logout");
            var credential = request.getCookies().getFirst("__Host-rikkei-refresh");
            if ((refresh || logout) && credential != null && reference.matches("(web|api)-[a-f0-9-]{36}")
                    && credential.getValue().startsWith(reference + ".")) {
                builder.headers(h -> h.set(HttpHeaders.COOKIE, credential.toString()));
                return chain.filter(exchange.mutate().request(builder.build()).build());
            }
            if (refresh || !reference.matches("web-[a-f0-9-]{36}") || cookie == null
                    || !cookie.getValue().startsWith(reference + ".")) {
                cors.apply(exchange);
                exchange.getResponse().setStatusCode(HttpStatus.UNAUTHORIZED);
                return exchange.getResponse().setComplete();
            }
            String token = cookie.getValue().substring(reference.length() + 1);
            builder.headers(h -> h.setBearerAuth(token));
        }
        return chain.filter(exchange.mutate().request(builder.build()).build());
    }
}
