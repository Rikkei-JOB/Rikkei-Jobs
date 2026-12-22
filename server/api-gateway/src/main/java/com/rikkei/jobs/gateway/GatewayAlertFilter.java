package com.rikkei.jobs.gateway;

import com.rikkei.jobs.observability.alert.AlertEvent;
import com.rikkei.jobs.observability.alert.AlertNotifier;
import java.time.Clock;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * NT-09: gateway chỉ báo lỗi 5xx do chính nó sinh ra: service phía sau sập, từ chối kết nối hoặc quá thời gian
 * (502/503/504). Service đã trả về 5xx thì service đó tự báo (AlertServletFilter), gateway bỏ qua để không báo hai lần.
 */
@Component
public class GatewayAlertFilter implements WebFilter, Ordered {

    private final AlertNotifier notifier;
    private final Clock clock = Clock.systemUTC();

    public GatewayAlertFilter(AlertNotifier notifier) {
        this.notifier = notifier;
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 10;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        if (!notifier.isActive()) {
            return chain.filter(exchange);
        }
        return chain.filter(exchange)
                .doOnError(error -> report(exchange, statusOf(error), error))
                .doOnSuccess(ignored -> {
                    HttpStatusCode status = exchange.getResponse().getStatusCode();
                    if (status != null && status.is5xxServerError() && !answeredByService(exchange)) {
                        report(exchange, status.value(), null);
                    }
                });
    }

    private static boolean answeredByService(ServerWebExchange exchange) {
        return exchange.getAttribute(ServerWebExchangeUtils.CLIENT_RESPONSE_ATTR) != null;
    }

    static int statusOf(Throwable error) {
        return error instanceof ResponseStatusException rse ? rse.getStatusCode().value() : 502;
    }

    private void report(ServerWebExchange exchange, int status, Throwable error) {
        if (status < 500) {
            return;
        }
        String detail = null;
        if (error != null) {
            Throwable root = error;
            while (root.getCause() != null && root.getCause() != root) {
                root = root.getCause();
            }
            detail = root.getClass().getSimpleName() + (root.getMessage() == null ? "" : ": " + root.getMessage());
        }
        notifier.notify(new AlertEvent(exchange.getRequest().getMethod().name(), exchange.getRequest().getPath().value(),
                status, clock.instant(), detail, exchange.getRequest().getId()));
    }
}
