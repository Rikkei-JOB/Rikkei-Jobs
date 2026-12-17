package com.rikkei.jobs.ai.client;

import com.rikkei.jobs.ai.config.AiProperties;
import com.rikkei.jobs.ai.config.AiProvider;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Chọn client theo provider của từng lần gọi, để quản trị đổi provider trong ai_config mà không cần khởi động lại.
 * Client HTTP được dựng một lần cho mỗi provider; thiếu API key thì lời gọi ném lỗi (AiService ghi ERROR, dùng câu mặc định).
 */
public class RoutingAiClient implements AiClient {

    private final AiProperties props;
    private final MockAiClient mock;
    private final Map<AiProvider, HttpAiClient> http = new ConcurrentHashMap<>();

    public RoutingAiClient(AiProperties props) {
        this.props = props;
        this.mock = new MockAiClient(props.getMockCvExtra(), props.getMockChatDelayMs());
    }

    @Override
    public AiReply complete(String prompt, AiOptions options) {
        if (options.provider() == AiProvider.MOCK) {
            return mock.complete(prompt, options);
        }
        return http(options.provider()).complete(prompt, options);
    }

    @Override
    public AiReply stream(ChatPrompt prompt, AiOptions options, Consumer<String> onDelta) {
        return (options.provider() == AiProvider.MOCK ? mock : http(options.provider())).stream(prompt, options, onDelta);
    }

    private HttpAiClient http(AiProvider provider) {
        return http.computeIfAbsent(provider, p -> new HttpAiClient(p, props.apiKeyFor(p),
                Duration.ofSeconds(props.getTimeoutSeconds())));
    }
}
