package com.rikkei.jobs.ai.dto.response;

import com.rikkei.jobs.ai.entity.AiCallStatus;
import com.rikkei.jobs.ai.entity.AiFeature;
import com.rikkei.jobs.ai.entity.AiLog;
import java.time.Instant;
import java.util.UUID;

public record AiLogResponse(
        long id,
        UUID userId,
        AiFeature feature,
        String provider,
        String model,
        String promptMasked,
        String response,
        Integer tokensIn,
        Integer tokensOut,
        Integer latencyMs,
        AiCallStatus status,
        String errorMessage,
        Instant createdAt) {

    public static AiLogResponse of(AiLog l) {
        return new AiLogResponse(l.getId(), l.getUserId(), l.getFeature(), l.getProvider(), l.getModel(),
                l.getPromptMasked(), l.getResponse(), l.getTokensIn(), l.getTokensOut(), l.getLatencyMs(),
                l.getStatus(), l.getErrorMessage(), l.getCreatedAt());
    }
}
