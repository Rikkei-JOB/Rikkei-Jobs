package com.rikkei.jobs.ai.config;

import com.rikkei.jobs.ai.client.AiClient;
import com.rikkei.jobs.ai.client.RoutingAiClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AiClientConfig {

    /** Provider, model… đọc từ bảng ai_config mỗi lần gọi; thiếu khoá không chặn service khởi động. */
    @Bean
    public AiClient aiClient(AiProperties props) {
        return new RoutingAiClient(props);
    }
}
