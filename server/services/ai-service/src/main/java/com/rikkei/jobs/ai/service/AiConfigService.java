package com.rikkei.jobs.ai.service;

import com.rikkei.jobs.ai.config.AiProperties;
import com.rikkei.jobs.ai.dto.request.AiConfigRequest;
import com.rikkei.jobs.ai.entity.AiConfig;
import com.rikkei.jobs.ai.repository.AiConfigRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * Cấu hình AI trong bảng ai_config. Đọc DB mỗi lần gọi AI (một truy vấn theo khoá chính, rẻ so với gọi mô hình),
 * nên đổi cấu hình có hiệu lực ngay cho mọi instance, không cần cache hay khởi động lại.
 */
@Service
@RequiredArgsConstructor
public class AiConfigService {

    static final BigDecimal DEFAULT_TEMPERATURE = new BigDecimal("0.70");
    static final int DEFAULT_MAX_TOKENS = 300;
    static final int DEFAULT_DAILY_LIMIT = 50;

    private final AiConfigRepository repository;
    private final AiProperties props;
    private final Clock clock;

    public AiConfig current() {
        return repository.findById(AiConfig.ID).orElseGet(this::createDefault);
    }

    public AiConfig update(AiConfigRequest req, UUID adminId) {
        AiConfig config = current();
        config.setProvider(req.provider());
        config.setModel(req.model() == null || req.model().isBlank() ? req.provider().defaultModel() : req.model().trim());
        config.setTemperature(req.temperature());
        config.setMaxTokens(req.maxTokens());
        config.setDailyLimitPerUser(req.dailyLimitPerUser());
        config.setEnabled(req.enabled());
        config.setUpdatedBy(adminId);
        config.setUpdatedAt(Instant.now(clock));
        return repository.save(config);
    }

    /** Lần đầu: dựng từ biến môi trường AI_PROVIDER / AI_MODEL để cấu hình cũ (trước AI-05) vẫn chạy y nguyên. */
    private AiConfig createDefault() {
        AiConfig config = new AiConfig(AiConfig.ID, props.getProvider(), props.effectiveModel(), DEFAULT_TEMPERATURE,
                DEFAULT_MAX_TOKENS, DEFAULT_DAILY_LIMIT, true, null, Instant.now(clock));
        try {
            return repository.saveAndFlush(config);
        } catch (DataIntegrityViolationException e) {
            // Hai lời gọi đầu tiên cùng tạo dòng: lấy dòng của lời gọi kia.
            return repository.findById(AiConfig.ID).orElseThrow(() -> e);
        }
    }
}
