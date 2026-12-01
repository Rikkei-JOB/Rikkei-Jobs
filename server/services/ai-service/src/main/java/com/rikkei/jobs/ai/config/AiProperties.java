package com.rikkei.jobs.ai.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Cấu hình gọi mô hình AI (app.ai.*). AI-05 sẽ chuyển các giá trị này vào bảng ai_config để đổi không cần deploy. */
@Getter
@Setter
@ConfigurationProperties(prefix = "app.ai")
public class AiProperties {

    private AiProvider provider = AiProvider.MOCK;
    private String apiKey;
    /** Trống thì dùng {@link AiProvider#defaultModel()}. */
    private String model;
    private int timeoutSeconds = 10;
    private int recommendationTtlHours = 24;

    public String effectiveModel() {
        return model == null || model.isBlank() ? provider.defaultModel() : model;
    }
}
