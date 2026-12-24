package com.rikkei.jobs.ai.dto.response;

import java.time.Instant;

/** GET /ai/status: FE dùng để báo "AI đang tạm tắt" và số lượt còn lại hôm nay. resetAt: lúc có lượt mới. */
public record AiStatusResponse(boolean enabled, String message, int dailyLimit, int usedToday, int remainingToday,
                               Instant resetAt) {
}
