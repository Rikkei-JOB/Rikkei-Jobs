package com.rikkei.jobs.ai.client;

import com.rikkei.jobs.ai.config.AiProperties;
import com.rikkei.jobs.ai.config.AiProvider;
import java.time.Duration;
import java.util.function.Consumer;

/** Chọn client theo từng lần gọi, để quản trị đổi nhà cung cấp trong ai_config mà không cần khởi động lại. */
public class RoutingAiClient implements AiClient {

    private final MockAiClient mock;
    private final HttpAiClient http;

    public RoutingAiClient(AiProperties props) {
        this.mock = new MockAiClient(props.getMockCvExtra(), props.getMockChatDelayMs());
        this.http = new HttpAiClient(Duration.ofSeconds(props.getTimeoutSeconds()));
    }

    @Override
    public AiReply complete(String prompt, AiOptions options) {
        return clientFor(options).complete(prompt, options);
    }

    @Override
    public AiReply stream(ChatPrompt prompt, AiOptions options, Consumer<String> onDelta) {
        return clientFor(options).stream(prompt, options, onDelta);
    }

    private AiClient clientFor(AiOptions options) {
        return options.provider() == AiProvider.MOCK ? mock : http;
    }
}
