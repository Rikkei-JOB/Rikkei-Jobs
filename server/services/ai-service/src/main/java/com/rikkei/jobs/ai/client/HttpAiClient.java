package com.rikkei.jobs.ai.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.rikkei.jobs.ai.config.AiProvider;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Gọi REST API của một provider (OpenAI, Gemini hoặc Claude). Model, nhiệt độ, max token lấy từ {@link AiOptions}
 * mỗi lần gọi. Không thử lại; sai khoá, hết hạn mức… đều ném exception.
 */
public class HttpAiClient implements AiClient {

    /** Model mới tính cả phần suy nghĩ vào max token, nên chừa thêm để câu trả lời không bị cắt. */
    private static final int THINKING_ROOM = 2048;

    private final AiProvider provider;
    private final String apiKey;
    private final RestClient restClient;

    public HttpAiClient(AiProvider provider, String apiKey, Duration timeout) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("Thiếu API key cho provider " + provider);
        }
        this.provider = provider;
        this.apiKey = apiKey;
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(timeout).build());
        factory.setReadTimeout(timeout);
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    @Override
    public AiReply complete(String prompt, AiOptions options) {
        AiReply reply = switch (provider) {
            case OPENAI -> openAi(prompt, options);
            case GEMINI -> gemini(prompt, options);
            case CLAUDE -> claude(prompt, options);
            case MOCK -> throw new IllegalStateException("mock không đi qua HttpAiClient");
        };
        if (reply.text() == null || reply.text().isBlank()) {
            throw new IllegalStateException(provider + " trả về rỗng");
        }
        return new AiReply(reply.text().trim(), reply.tokensIn(), reply.tokensOut());
    }

    private AiReply openAi(String prompt, AiOptions o) {
        JsonNode body = restClient.post()
                .uri("https://api.openai.com/v1/chat/completions")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                // GPT-6 không nhận temperature và max_tokens.
                .body(Map.of("model", o.model(), "max_completion_tokens", o.maxTokens() + THINKING_ROOM, "reasoning_effort", "low",
                        "messages", List.of(Map.of("role", "user", "content", prompt))))
                .retrieve()
                .body(JsonNode.class);
        if (body == null) {
            return new AiReply(null, null, null);
        }
        JsonNode usage = body.path("usage");
        return new AiReply(body.path("choices").path(0).path("message").path("content").asText(null),
                intOrNull(usage, "prompt_tokens"), intOrNull(usage, "completion_tokens"));
    }

    private AiReply gemini(String prompt, AiOptions o) {
        JsonNode body = restClient.post()
                .uri("https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent", o.model())
                .header("x-goog-api-key", apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("contents", List.of(Map.of("parts", List.of(Map.of("text", prompt)))),
                        // Không gửi temperature (Gemini mới bỏ) và thinkingLevel (Gemini 2.5 không có) để đổi model nào cũng chạy.
                        "generationConfig", Map.of("maxOutputTokens", o.maxTokens() + THINKING_ROOM)))
                .retrieve()
                .body(JsonNode.class);
        if (body == null) {
            return new AiReply(null, null, null);
        }
        JsonNode usage = body.path("usageMetadata");
        return new AiReply(
                body.path("candidates").path(0).path("content").path("parts").path(0).path("text").asText(null),
                intOrNull(usage, "promptTokenCount"), intOrNull(usage, "candidatesTokenCount"));
    }

    private AiReply claude(String prompt, AiOptions o) {
        JsonNode body = restClient.post()
                .uri("https://api.anthropic.com/v1/messages")
                .header("x-api-key", apiKey)
                .header("anthropic-version", "2023-06-01")
                .contentType(MediaType.APPLICATION_JSON)
                // Claude đời 5 trả 400 nếu gửi temperature khác mặc định.
                .body(Map.of("model", o.model(), "max_tokens", o.maxTokens() + THINKING_ROOM, "output_config", Map.of("effort", "low"),
                        "messages", List.of(Map.of("role", "user", "content", prompt))))
                .retrieve()
                .body(JsonNode.class);
        if (body == null) {
            return new AiReply(null, null, null);
        }
        JsonNode usage = body.path("usage");
        // Khối đầu có thể là phần suy nghĩ (không có text) nên lấy khối text đầu tiên.
        return new AiReply(body.path("content").findPath("text").asText(null),
                intOrNull(usage, "input_tokens"), intOrNull(usage, "output_tokens"));
    }

    private static Integer intOrNull(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isNumber() ? value.asInt() : null;
    }
}
