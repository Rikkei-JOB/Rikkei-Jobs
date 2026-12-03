package com.rikkei.jobs.ai.dto.response;

/** GET /ai/status: FE dùng để báo "AI đang tạm tắt" và số lượt còn lại hôm nay. */
public record AiStatusResponse(boolean enabled, String message, int dailyLimit, int usedToday, int remainingToday) {
}
