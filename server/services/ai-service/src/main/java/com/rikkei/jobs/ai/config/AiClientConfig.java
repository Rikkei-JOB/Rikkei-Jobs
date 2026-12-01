package com.rikkei.jobs.ai.config;

import com.rikkei.jobs.ai.client.AiClient;
import com.rikkei.jobs.ai.client.HttpAiClient;
import com.rikkei.jobs.ai.client.MockAiClient;
import java.time.Duration;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Slf4j
@Configuration
public class AiClientConfig {

    /** Sai cấu hình (vd thiếu khoá) không chặn service khởi động: mọi lời gọi lỗi và tính năng dùng câu mặc định. */
    @Bean
    public AiClient aiClient(AiProperties props) {
        log.info("AI_PROVIDER={}, model={}", props.getProvider(), props.effectiveModel());
        if (props.getProvider() == AiProvider.MOCK) {
            return new MockAiClient();
        }
        try {
            return new HttpAiClient(props.getProvider(), props.getApiKey(), props.effectiveModel(),
                    Duration.ofSeconds(props.getTimeoutSeconds()));
        } catch (IllegalStateException e) {
            log.error("Không dựng được AiClient: {}", e.getMessage());
            return prompt -> {
                throw e;
            };
        }
    }
}
