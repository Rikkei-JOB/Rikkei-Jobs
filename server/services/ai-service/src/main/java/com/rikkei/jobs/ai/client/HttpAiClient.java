package com.rikkei.jobs.ai.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.ai.config.AiProvider;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Gọi REST API của một provider (OpenAI, Gemini hoặc Claude). Model, nhiệt độ, max token lấy từ {@link AiOptions}
 * mỗi lần gọi. Không thử lại; sai khoá, hết hạn mức… đều ném exception.
 */
public class HttpAiClient implements AiClient {

    /** Model mới tính cả phần suy nghĩ vào max token, nên chừa thêm để câu trả lời không bị cắt. */
    private static final int THINKING_ROOM = 2048;
    private static final ObjectMapper JSON = new ObjectMapper();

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

    /** Cả ba hãng đều trả SSE: mỗi dòng "data: {json}" là một mẩu chữ hoặc số token. */
    @Override
    public AiReply stream(ChatPrompt prompt, AiOptions options, Consumer<String> onDelta) {
        RestClient.RequestBodySpec request = switch (provider) {
            case OPENAI -> restClient.post().uri("https://api.openai.com/v1/chat/completions")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey);
            case GEMINI -> restClient.post().uri(
                            "https://generativelanguage.googleapis.com/v1beta/models/{model}:streamGenerateContent?alt=sse",
                            options.model())
                    .header("x-goog-api-key", apiKey);
            case CLAUDE -> restClient.post().uri("https://api.anthropic.com/v1/messages")
                    .header("x-api-key", apiKey).header("anthropic-version", "2023-06-01");
            case MOCK -> throw new IllegalStateException("mock không đi qua HttpAiClient");
        };
        return request.contentType(MediaType.APPLICATION_JSON).body(streamBody(prompt, options))
                .exchange((req, res) -> readStream(res, onDelta));
    }

    private Map<String, Object> streamBody(ChatPrompt prompt, AiOptions o) {
        int maxTokens = o.maxTokens() + THINKING_ROOM;
        List<Map<String, Object>> messages = new ArrayList<>();
        if (provider == AiProvider.GEMINI) {
            prompt.turns().forEach(t -> messages.add(Map.of("role", t.fromUser() ? "user" : "model",
                    "parts", List.of(Map.of("text", t.content())))));
            return Map.of("systemInstruction", Map.of("parts", List.of(Map.of("text", prompt.system()))),
                    "contents", messages, "generationConfig", Map.of("maxOutputTokens", maxTokens));
        }
        if (provider == AiProvider.OPENAI) {
            messages.add(Map.of("role", "system", "content", prompt.system()));
        }
        prompt.turns().forEach(t -> messages.add(Map.of("role", t.fromUser() ? "user" : "assistant", "content", t.content())));
        return provider == AiProvider.OPENAI
                ? Map.of("model", o.model(), "max_completion_tokens", maxTokens, "reasoning_effort", "low",
                        "stream", true, "stream_options", Map.of("include_usage", true), "messages", messages)
                : Map.of("model", o.model(), "max_tokens", maxTokens, "output_config", Map.of("effort", "low"),
                        "stream", true, "system", prompt.system(), "messages", messages);
    }

    private AiReply readStream(ClientHttpResponse res, Consumer<String> onDelta) throws IOException {
        if (res.getStatusCode().isError()) {
            throw new IllegalStateException(provider + " trả HTTP " + res.getStatusCode().value() + ": "
                    + new String(res.getBody().readNBytes(300), StandardCharsets.UTF_8));
        }
        StringBuilder text = new StringBuilder();
        Integer tokensIn = null;
        Integer tokensOut = null;
        BufferedReader lines = new BufferedReader(new InputStreamReader(res.getBody(), StandardCharsets.UTF_8));
        for (String line; (line = lines.readLine()) != null; ) {
            String data = line.startsWith("data:") ? line.substring(5).strip() : "";
            if (!data.startsWith("{")) {
                // Dòng trống, "event: ..." hoặc "[DONE]" của OpenAI.
                continue;
            }
            JsonNode event = JSON.readTree(data);
            if (event.hasNonNull("error")) {
                throw new IllegalStateException(provider + " báo lỗi: " + event.path("error").path("message").asText());
            }
            String delta = switch (provider) {
                case OPENAI -> event.path("choices").path(0).path("delta").path("content").asText("");
                case GEMINI -> event.path("candidates").path(0).path("content").path("parts").path(0).path("text").asText("");
                // Mẩu suy nghĩ có "thinking" thay cho "text" nên cho ra chuỗi rỗng.
                default -> event.path("delta").path("text").asText("");
            };
            JsonNode usage = switch (provider) {
                case OPENAI -> event.path("usage");
                case GEMINI -> event.path("usageMetadata");
                default -> event.has("message") ? event.path("message").path("usage") : event.path("usage");
            };
            tokensIn = firstNonNull(intOrNull(usage, switch (provider) {
                case OPENAI -> "prompt_tokens";
                case GEMINI -> "promptTokenCount";
                default -> "input_tokens";
            }), tokensIn);
            tokensOut = firstNonNull(intOrNull(usage, switch (provider) {
                case OPENAI -> "completion_tokens";
                case GEMINI -> "candidatesTokenCount";
                default -> "output_tokens";
            }), tokensOut);
            if (!delta.isEmpty()) {
                text.append(delta);
                onDelta.accept(delta);
            }
        }
        return new AiReply(text.toString(), tokensIn, tokensOut);
    }

    private static Integer firstNonNull(Integer a, Integer b) {
        return a != null ? a : b;
    }

    private static Integer intOrNull(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isNumber() ? value.asInt() : null;
    }
}
