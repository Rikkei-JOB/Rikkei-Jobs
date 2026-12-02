package com.rikkei.jobs.common.config.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * NT-16: đo thời gian xử lý mỗi request ở service và trả về header {@code X-Response-Time} (ví dụ "37ms").
 * Header được đặt trước khi body ghi ra (qua {@link ResponseTimeResponseWrapper}), vì sau đó response đã commit.
 * Request chậm hơn ngưỡng ghi log WARN để dễ tìm; còn lại ở DEBUG để không làm ồn log.
 */
@Slf4j
public class ResponseTimeFilter extends OncePerRequestFilter implements Ordered {

    public static final String HEADER = "X-Response-Time";
    private static final long SLOW_MS = 1000;

    @Override
    public int getOrder() {
        // Chạy ngoài cùng để đo cả bảo mật và xử lý lỗi.
        return Ordered.HIGHEST_PRECEDENCE;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long started = System.nanoTime();
        ResponseTimeResponseWrapper wrapped = new ResponseTimeResponseWrapper(response, started);
        try {
            chain.doFilter(request, wrapped);
        } finally {
            wrapped.stamp();
            long elapsed = (System.nanoTime() - started) / 1_000_000;
            if (elapsed >= SLOW_MS) {
                log.warn("{} {} -> {} trong {} ms", request.getMethod(), request.getRequestURI(), response.getStatus(), elapsed);
            } else if (log.isDebugEnabled()) {
                log.debug("{} {} -> {} trong {} ms", request.getMethod(), request.getRequestURI(), response.getStatus(), elapsed);
            }
        }
    }
}
