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

/** Gọi REST API của OpenAI, Gemini hoặc Claude. Không thử lại; sai khoá, hết hạn mức… đều ném exception. */
public class HttpAiClient implements AiClient {

    private static final int MAX_TOKENS = 300;

    private final AiProvider provider;
    private final String apiKey;
    private final String model;
    private final RestClient restClient;

    public HttpAiClient(AiProvider provider, String apiKey, String model, Duration timeout) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("Thiếu AI_API_KEY cho AI_PROVIDER=" + provider);
        }
        this.provider = provider;
        this.apiKey = apiKey;
        this.model = model;
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(timeout).build());
        factory.setReadTimeout(timeout);
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    @Override
    public String complete(String prompt) {
        String text = switch (provider) {
            case OPENAI -> openAi(prompt);
            case GEMINI -> gemini(prompt);
            case CLAUDE -> claude(prompt);
            case MOCK -> throw new IllegalStateException("mock không đi qua HttpAiClient");
        };
        if (text == null || text.isBlank()) {
            throw new IllegalStateException(provider + " trả về rỗng");
        }
        return text.trim();
    }

    private String openAi(String prompt) {
        JsonNode body = restClient.post()
                .uri("https://api.openai.com/v1/chat/completions")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("model", model, "max_tokens", MAX_TOKENS,
                        "messages", List.of(Map.of("role", "user", "content", prompt))))
                .retrieve()
                .body(JsonNode.class);
        return body == null ? null : body.path("choices").path(0).path("message").path("content").asText(null);
    }

    private String gemini(String prompt) {
        JsonNode body = restClient.post()
                .uri("https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent", model)
                .header("x-goog-api-key", apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("contents", List.of(Map.of("parts", List.of(Map.of("text", prompt)))),
                        "generationConfig", Map.of("maxOutputTokens", MAX_TOKENS)))
                .retrieve()
                .body(JsonNode.class);
        return body == null ? null
                : body.path("candidates").path(0).path("content").path("parts").path(0).path("text").asText(null);
    }

    private String claude(String prompt) {
        JsonNode body = restClient.post()
                .uri("https://api.anthropic.com/v1/messages")
                .header("x-api-key", apiKey)
                .header("anthropic-version", "2023-06-01")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("model", model, "max_tokens", MAX_TOKENS,
                        "messages", List.of(Map.of("role", "user", "content", prompt))))
                .retrieve()
                .body(JsonNode.class);
        return body == null ? null : body.path("content").path(0).path("text").asText(null);
    }
}
