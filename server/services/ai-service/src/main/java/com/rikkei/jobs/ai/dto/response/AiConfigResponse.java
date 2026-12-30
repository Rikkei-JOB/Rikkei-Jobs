package com.rikkei.jobs.ai.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Cấu hình AI đang dùng. baseUrl null khi dùng Mock. keyStorageReady: máy chủ có AI_KEY_ENCRYPTION_KEY nên lưu được API key.
 * keyLast4: 4 ký tự cuối của key đang dùng được, null khi chưa có; không bao giờ trả cả key.
 */
public record AiConfigResponse(
        String providerName,
        String baseUrl,
        String model,
        BigDecimal temperature,
        int maxTokens,
        int dailyLimitPerUser,
        boolean enabled,
        UUID updatedBy,
        Instant updatedAt,
        boolean keyStorageReady,
        String keyLast4) {
}
