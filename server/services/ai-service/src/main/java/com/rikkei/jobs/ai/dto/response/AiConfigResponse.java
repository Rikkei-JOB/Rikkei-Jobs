package com.rikkei.jobs.ai.dto.response;

import com.rikkei.jobs.ai.config.AiProvider;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Cấu hình AI đang dùng; providers cho biết provider nào đã có API key trong biến môi trường. */
public record AiConfigResponse(
        AiProvider provider,
        String model,
        BigDecimal temperature,
        int maxTokens,
        int dailyLimitPerUser,
        boolean enabled,
        UUID updatedBy,
        Instant updatedAt,
        List<ProviderOption> providers) {

    public record ProviderOption(AiProvider provider, String defaultModel, boolean keyConfigured) {
    }
}
