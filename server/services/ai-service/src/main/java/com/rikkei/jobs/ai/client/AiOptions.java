package com.rikkei.jobs.ai.client;

import com.rikkei.jobs.ai.config.AiProvider;

/** Tham số của một lần gọi, lấy từ bảng ai_config tại thời điểm gọi. MOCK không có baseUrl và apiKey. */
public record AiOptions(AiProvider provider, String baseUrl, String apiKey, String model, double temperature, int maxTokens) {

    /** Không để API key lọt vào log. */
    @Override
    public String toString() {
        return "AiOptions[" + provider + ", " + baseUrl + ", " + model + ", " + temperature + ", " + maxTokens + "]";
    }
}
