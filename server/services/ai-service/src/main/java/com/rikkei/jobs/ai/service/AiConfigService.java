package com.rikkei.jobs.ai.service;

import com.rikkei.jobs.ai.client.AiBaseUrl;
import com.rikkei.jobs.ai.client.AiOptions;
import com.rikkei.jobs.ai.client.AiProviderCheck;
import com.rikkei.jobs.ai.config.AiKeyCrypto;
import com.rikkei.jobs.ai.config.AiProperties;
import com.rikkei.jobs.ai.config.AiProvider;
import com.rikkei.jobs.ai.dto.request.AiConfigRequest;
import com.rikkei.jobs.ai.entity.AiConfig;
import com.rikkei.jobs.ai.exception.AiBlockedException;
import com.rikkei.jobs.ai.repository.AiConfigRepository;
import com.rikkei.jobs.common.config.exception.BadRequestException;
import java.math.BigDecimal;
import java.security.GeneralSecurityException;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Cấu hình AI trong bảng ai_config. Đọc DB mỗi lần gọi AI (một truy vấn theo khoá chính, rẻ so với gọi mô hình),
 * nên đổi cấu hình có hiệu lực ngay cho mọi instance, không cần cache hay khởi động lại.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiConfigService {

    static final BigDecimal DEFAULT_TEMPERATURE = new BigDecimal("0.70");
    static final int DEFAULT_MAX_TOKENS = 300;
    static final int DEFAULT_DAILY_LIMIT = 30;

    private final AiConfigRepository repository;
    private final AiProperties props;
    private final Clock clock;
    private final AiKeyCrypto crypto;
    private final AiProviderCheck providerCheck;

    public AiConfig current() {
        return repository.findById(AiConfig.ID).orElseGet(this::createDefault);
    }

    public AiConfig update(AiConfigRequest req, UUID adminId) {
        AiConfig config = current();
        String name = req.providerName().trim();
        boolean mock = name.equalsIgnoreCase(AiProvider.MOCK.label());
        AiBaseUrl api = mock ? new AiBaseUrl(AiProvider.MOCK, null) : AiBaseUrl.parse(req.baseUrl());
        String model = mock ? AiProvider.MOCK.defaultModel() : req.model() == null ? "" : req.model().trim();
        if (model.isEmpty()) {
            throw new BadRequestException("Nhập tên mô hình AI.");
        }
        boolean newKey = !mock && req.apiKey() != null && !req.apiKey().isBlank();
        boolean sameApi = Objects.equals(api.url(), config.getBaseUrl());
        // Đổi địa chỉ thì không dùng lại key cũ, để key của hãng này không bị gửi sang nơi khác.
        String apiKey = newKey ? validKey(req.apiKey()) : sameApi ? decryptKey(config) : null;
        if (!mock && req.enabled()) {
            if (apiKey == null) {
                throw new BadRequestException("Nhập API key cho nhà cung cấp này.");
            }
            // Không hỏi thử khi tắt AI hoặc chỉ đổi hạn mức: nhà cung cấp đang lỗi thì vẫn phải tắt được AI.
            if (newKey || !sameApi || !config.isEnabled() || !config.getModel().equals(model)) {
                providerCheck.requireUsable(new AiOptions(api.provider(), api.url(), apiKey, model,
                        req.temperature().doubleValue(), req.maxTokens()));
            }
        }
        if (newKey) {
            config.setKeyEncrypted(crypto.encrypt(api.provider(), apiKey));
            config.setKeyLast4(apiKey.substring(apiKey.length() - 4));
        } else if (!sameApi) {
            config.setKeyEncrypted(null);
            config.setKeyLast4(null);
        }
        config.setProvider(api.provider());
        config.setProviderName(mock ? AiProvider.MOCK.label() : name);
        config.setBaseUrl(api.url());
        config.setModel(model);
        config.setTemperature(req.temperature());
        config.setMaxTokens(req.maxTokens());
        config.setDailyLimitPerUser(req.dailyLimitPerUser());
        config.setEnabled(req.enabled());
        config.setUpdatedBy(adminId);
        config.setUpdatedAt(Instant.now(clock));
        return repository.save(config);
    }

    public AiOptions options(AiConfig c) {
        return new AiOptions(c.getProvider(), c.getBaseUrl(), decryptKey(c), c.getModel(),
                c.getTemperature().doubleValue(), c.getMaxTokens());
    }

    public boolean keyStorageReady() {
        return crypto.ready();
    }

    /** null khi chưa có key hoặc không giải mã được (AI_KEY_ENCRYPTION_KEY thiếu hay đã đổi). */
    public String usableKeyLast4(AiConfig c) {
        return decryptKey(c) == null ? null : c.getKeyLast4();
    }

    private String validKey(String input) {
        String key = input.trim();
        // Key đi vào header HTTP nên chỉ nhận ký tự ASCII in được, không khoảng trắng.
        if (!key.matches("[\\x21-\\x7E]{8,500}")) {
            throw new BadRequestException("API key phải dài 8–500 ký tự, không có khoảng trắng hay dấu tiếng Việt.");
        }
        if (!crypto.ready()) {
            throw new AiBlockedException(HttpStatus.SERVICE_UNAVAILABLE, "AI_KEY_STORAGE_UNAVAILABLE",
                    "Máy chủ chưa đặt AI_KEY_ENCRYPTION_KEY nên chưa lưu được API key.");
        }
        return key;
    }

    private String decryptKey(AiConfig c) {
        if (c.getKeyEncrypted() == null || !crypto.ready()) {
            return null;
        }
        try {
            return crypto.decrypt(c.getProvider(), c.getKeyEncrypted());
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            log.warn("Không giải mã được API key: AI_KEY_ENCRYPTION_KEY đã đổi? Cần nhập lại key ở màn Cấu hình AI.");
            return null;
        }
    }

    /** Lần đầu: dựng từ biến môi trường AI_PROVIDER / AI_MODEL để cấu hình cũ (trước AI-05) vẫn chạy y nguyên. */
    private AiConfig createDefault() {
        AiConfig config = new AiConfig(AiConfig.ID, props.getProvider(), props.getProvider().label(),
                props.getProvider().baseUrl(), null, null, props.effectiveModel(), DEFAULT_TEMPERATURE,
                DEFAULT_MAX_TOKENS, DEFAULT_DAILY_LIMIT, true, null, Instant.now(clock));
        try {
            return repository.saveAndFlush(config);
        } catch (DataIntegrityViolationException e) {
            // Hai lời gọi đầu tiên cùng tạo dòng: lấy dòng của lời gọi kia.
            return repository.findById(AiConfig.ID).orElseThrow(() -> e);
        }
    }
}
