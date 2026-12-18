package com.rikkei.jobs.learning.dto.response;

/** Mức sẵn sàng với mục tiêu: lúc bắt đầu lộ trình và hiện tại ({@code current} có thể {@code null}). */
public record ReadinessResponse(int atStart, Integer current) {
}
