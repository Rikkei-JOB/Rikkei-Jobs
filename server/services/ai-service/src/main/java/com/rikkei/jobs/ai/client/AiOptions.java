package com.rikkei.jobs.ai.client;

import com.rikkei.jobs.ai.config.AiProvider;

/** Tham số của một lần gọi, lấy từ bảng ai_config tại thời điểm gọi. */
public record AiOptions(AiProvider provider, String model, double temperature, int maxTokens) {
}
