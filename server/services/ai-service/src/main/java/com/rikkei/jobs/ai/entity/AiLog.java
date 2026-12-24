package com.rikkei.jobs.ai.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Một lần gọi AI (kể cả bị chặn). Prompt và phản hồi lưu bản đã che dữ liệu cá nhân. */
@Entity
@Table(name = "ai_logs")
@Getter
@NoArgsConstructor
public class AiLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id")
    private UUID userId;

    @Enumerated(EnumType.STRING)
    private AiFeature feature;

    private String provider;

    private String model;

    @Column(name = "prompt_masked")
    private String promptMasked;

    private String response;

    @Column(name = "tokens_in")
    private Integer tokensIn;

    @Column(name = "tokens_out")
    private Integer tokensOut;

    @Column(name = "latency_ms")
    private Integer latencyMs;

    @Enumerated(EnumType.STRING)
    private AiCallStatus status;

    @Column(name = "error_message")
    private String errorMessage;

    @Column(name = "created_at")
    private Instant createdAt;

    @SuppressWarnings("java:S107")
    public AiLog(UUID userId, AiFeature feature, String provider, String model, String promptMasked, String response,
            Integer tokensIn, Integer tokensOut, Integer latencyMs, AiCallStatus status, String errorMessage,
            Instant createdAt) {
        this.userId = userId;
        this.feature = feature;
        this.provider = provider;
        this.model = model;
        this.promptMasked = promptMasked;
        this.response = response;
        this.tokensIn = tokensIn;
        this.tokensOut = tokensOut;
        this.latencyMs = latencyMs;
        this.status = status;
        this.errorMessage = errorMessage == null || errorMessage.length() <= 500 ? errorMessage
                : errorMessage.substring(0, 500);
        this.createdAt = createdAt;
    }
}
