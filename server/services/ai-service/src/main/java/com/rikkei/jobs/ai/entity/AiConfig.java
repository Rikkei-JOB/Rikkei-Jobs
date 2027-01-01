package com.rikkei.jobs.ai.entity;

import com.rikkei.jobs.ai.config.AiProvider;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Cấu hình AI đang dùng: một dòng duy nhất id = 1, quản trị đổi qua PUT /admin/ai-config. */
@Entity
@Table(name = "ai_config")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class AiConfig {

    public static final short ID = 1;

    @Id
    private short id;

    @Enumerated(EnumType.STRING)
    private AiProvider provider;

    /** Tên do quản trị gõ, ghi vào ai_logs. */
    @Column(name = "provider_name")
    private String providerName;

    /** null khi dùng Mock. */
    @Column(name = "base_url")
    private String baseUrl;

    /** API key đã mã hoá (AiKeyCrypto), null khi chưa nhập. */
    @Column(name = "key_encrypted")
    private String keyEncrypted;

    @Column(name = "key_last4")
    private String keyLast4;

    private String model;

    private BigDecimal temperature;

    @Column(name = "max_tokens")
    private int maxTokens;

    @Column(name = "daily_limit_per_user")
    private int dailyLimitPerUser;

    private boolean enabled;

    @Column(name = "updated_by")
    private UUID updatedBy;

    @Column(name = "updated_at")
    private Instant updatedAt;
}
