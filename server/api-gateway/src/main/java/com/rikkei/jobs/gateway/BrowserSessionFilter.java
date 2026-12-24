package com.rikkei.jobs.gateway;

import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.server.*;
import reactor.core.publisher.Mono;

/** A cookie alone must never authorize a request, even on same-site navigations. */
@Component
public class BrowserSessionFilter implements WebFilter {
    private static final String COOKIE = "__Host-rikkei";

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
        if (auth != null && auth.startsWith("Bearer web-")) {
            String reference = auth.substring(7);
            if (!reference.matches("web-[a-f0-9-]{36}") || cookie == null
                    || !cookie.getValue().startsWith(reference + ".")) {
                exchange.getResponse().setStatusCode(HttpStatus.UNAUTHORIZED);
                return exchange.getResponse().setComplete();
            }
            if (HttpMethod.POST.equals(request.getMethod())
                    && request.getPath().value().equals("/api/v1/auth/logout")) {
                exchange.getResponse().addCookie(ResponseCookie.from(COOKIE, "").secure(true)
                        .httpOnly(true).sameSite("Lax").path("/").maxAge(0).build());
                exchange.getResponse().setStatusCode(HttpStatus.NO_CONTENT);
                return exchange.getResponse().setComplete();
            }
            String token = cookie.getValue().substring(reference.length() + 1);
            builder.headers(h -> h.setBearerAuth(token));
        }
        return chain.filter(exchange.mutate().request(builder.build()).build());
    }
}
