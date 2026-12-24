package com.rikkei.jobs.gateway;

import java.net.InetSocketAddress;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;

import static org.assertj.core.api.Assertions.assertThat;

class GatewayRateLimitFilterTest {
    private static final String SITE = "https://jobs.example";
    private static final String PEER = "192.0.2.1";

    private HttpStatus call(GatewayRateLimitFilter filter, String peer, String forwarded) {
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/v1/public/jobs")
                .remoteAddress(new InetSocketAddress(peer, 8080)).header("X-Forwarded-For", forwarded));
        filter.filter(exchange, next -> {
            next.getResponse().setStatusCode(HttpStatus.OK);
            return next.getResponse().setComplete();
        }).block();
        return HttpStatus.valueOf(exchange.getResponse().getStatusCode().value());
    }

    @Test
    void directClientsAreSeparatedBySocketIpOnly() {
        var filter = new GatewayRateLimitFilter(1, 10, "", SITE);
        assertThat(call(filter, PEER, "192.0.2.2")).isEqualTo(HttpStatus.OK);
        assertThat(call(filter, PEER, "192.0.2.3")).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(call(filter, "192.0.2.4", "192.0.2.2")).isEqualTo(HttpStatus.OK);
    }

    @Test
    void trustedProxyUsesFinalHopAndCanonicalizesIpv6() {
        var filter = new GatewayRateLimitFilter(1, 10, PEER, SITE);
        assertThat(call(filter, PEER, "192.0.2.5, 2001:db8::1")).isEqualTo(HttpStatus.OK);
        assertThat(call(filter, PEER, "2001:db8:0:0:0:0:0:1")).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(call(filter, PEER, "192.0.2.5")).isEqualTo(HttpStatus.OK);
        assertThat(call(filter, PEER, "invalid")).isEqualTo(HttpStatus.OK);
        assertThat(call(filter, PEER, "invalid-again")).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(call(filter, "192.0.2.8", "192.0.2.6")).isEqualTo(HttpStatus.OK);
        assertThat(call(filter, "192.0.2.8", "192.0.2.7")).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
    }
}
