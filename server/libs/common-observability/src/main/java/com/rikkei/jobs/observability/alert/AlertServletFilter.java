package com.rikkei.jobs.observability.alert;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * NT-09: mọi response 5xx của service (kể cả lỗi văng ra khỏi DispatcherServlet) đều gửi cảnh báo qua {@link AlertNotifier}.
 *
 * <p>Đứng ngay sau bộ lọc tracing của Spring ({@code HIGHEST_PRECEDENCE + 1}) để còn đọc được traceId trong MDC,
 * và trước Spring Security để không bỏ sót lỗi phát sinh trong chuỗi bảo mật.
 */
public class AlertServletFilter extends OncePerRequestFilter implements Ordered {

    /** Bộ xử lý lỗi chung (common-core) đặt exception vào thuộc tính này khi nó tự trả 500, để tin cảnh báo có tên lỗi. */
    public static final String ERROR_ATTRIBUTE = "com.rikkei.jobs.alert.error";

    /** Giá trị của HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE (spring-webmvc), để gom lỗi theo mẫu route. */
    static final String BEST_MATCHING_PATTERN = "org.springframework.web.servlet.HandlerMapping.bestMatchingPattern";

    private final AlertNotifier notifier;
    private final Clock clock;

    public AlertServletFilter(AlertNotifier notifier) {
        this(notifier, Clock.systemUTC());
    }

    AlertServletFilter(AlertNotifier notifier, Clock clock) {
        this.notifier = notifier;
        this.clock = clock;
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 10;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !notifier.isActive();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        try {
            chain.doFilter(request, response);
        } catch (IOException | ServletException | RuntimeException e) {
            report(request, 500, e);
            throw e;
        }
        if (response.getStatus() >= 500) {
            Object handled = request.getAttribute(ERROR_ATTRIBUTE);
            report(request, response.getStatus(), handled instanceof Throwable t ? t : null);
        }
    }

    private void report(HttpServletRequest request, int status, Throwable error) {
        Object pattern = request.getAttribute(BEST_MATCHING_PATTERN);
        String path = pattern instanceof String p ? p : request.getRequestURI();
        notifier.notify(new AlertEvent(request.getMethod(), path, status, clock.instant(), describe(error), MDC.get("traceId")));
    }

    static String describe(Throwable error) {
        if (error == null) {
            return null;
        }
        Throwable root = error;
        while (root.getCause() != null && root.getCause() != root && root instanceof ServletException) {
            root = root.getCause();
        }
        String message = root.getMessage();
        return root.getClass().getSimpleName() + (message == null || message.isBlank() ? "" : ": " + message);
    }
}
