package com.rikkei.jobs.ai.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.rikkei.jobs.ai.client.ChatPrompt.Turn;
import com.rikkei.jobs.ai.config.AiProvider;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.response.DefaultResponseCreator;
import org.springframework.web.client.RestClient;

/** Dạng request/response của model mặc định từng hãng, không cần API key. */
class HttpAiClientTest {

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

    private HttpAiClient client() {
        HttpAiClient client = new HttpAiClient(Duration.ofSeconds(1));
        ReflectionTestUtils.setField(client, "restClient", builder.build());
        return client;
    }

    private static AiOptions options(AiProvider provider) {
        boolean custom = provider == AiProvider.CUSTOM;
        return new AiOptions(provider, custom ? "https://api.example.test/openai/v1" : provider.baseUrl(), "key",
                custom ? "org/model-1" : provider.defaultModel(), 0.7, 300);
    }

    private AiReply call(AiProvider provider) {
        AiReply reply = client().complete("prompt", options(provider));
        server.verify();
        return reply;
    }

    @Test
    void openAi() {
        server.expect(requestTo("https://api.openai.com/v1/chat/completions"))
                .andExpect(jsonPath("$.model").value("gpt-6-luna"))
                .andExpect(jsonPath("$.max_completion_tokens").value(2348))
                .andExpect(jsonPath("$.max_tokens").doesNotExist())
                .andExpect(jsonPath("$.temperature").doesNotExist())
                .andRespond(withSuccess("{\"choices\":[{\"message\":{\"content\":\"ok\"}}],"
                        + "\"usage\":{\"prompt_tokens\":9,\"completion_tokens\":7}}", MediaType.APPLICATION_JSON));

        assertThat(call(AiProvider.OPENAI)).isEqualTo(new AiReply("ok", 9, 7));
    }

    @Test
    void customUsesPlainOpenAiFormat() {
        server.expect(requestTo("https://api.example.test/openai/v1/chat/completions"))
                .andExpect(header("Authorization", "Bearer key"))
                .andExpect(jsonPath("$.model").value("org/model-1"))
                .andExpect(jsonPath("$.max_tokens").value(2348))
                .andExpect(jsonPath("$.max_completion_tokens").doesNotExist())
                .andExpect(jsonPath("$.reasoning_effort").doesNotExist())
                .andRespond(withSuccess("{\"choices\":[{\"message\":{\"content\":\"ok\"}}]}", MediaType.APPLICATION_JSON));
        assertThat(call(AiProvider.CUSTOM)).isEqualTo(new AiReply("ok", null, null));

        server.reset();
        server.expect(requestTo("https://api.example.test/openai/v1/chat/completions"))
                .andExpect(jsonPath("$.stream").value(true))
                .andExpect(jsonPath("$.stream_options").doesNotExist())
                .andExpect(jsonPath("$.messages[0].role").value("system"))
                .andRespond(sse("data: {\"choices\":[{\"delta\":{\"content\":\"chào\"}}]}", "data: [DONE]"));
        assertThat(stream(AiProvider.CUSTOM).text()).isEqualTo("chào");
    }

    @Test
    void missingKeyFailsBeforeCalling() {
        assertThatThrownBy(() -> client().complete("x", new AiOptions(AiProvider.OPENAI, "https://api.openai.com/v1", null, "m", 1, 1)))
                .hasMessageContaining("Thiếu API key");
    }

    @Test
    void claudeSkipsTheThinkingBlock() {
        server.expect(requestTo("https://api.anthropic.com/v1/messages"))
                .andExpect(jsonPath("$.model").value("claude-haiku-5-5"))
                .andExpect(jsonPath("$.max_tokens").value(2348))
                .andExpect(jsonPath("$.temperature").doesNotExist())
                .andRespond(withSuccess("{\"content\":[{\"type\":\"thinking\",\"thinking\":\"\",\"signature\":\"s\"},"
                        + "{\"type\":\"text\",\"text\":\"ok\"}],\"usage\":{\"input_tokens\":9,\"output_tokens\":7}}", MediaType.APPLICATION_JSON));

        assertThat(call(AiProvider.CLAUDE)).isEqualTo(new AiReply("ok", 9, 7));
    }

    @Test
    void gemini() {
        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.1-flash-lite:generateContent"))
                .andExpect(jsonPath("$.generationConfig.maxOutputTokens").value(2348))
                .andExpect(jsonPath("$.generationConfig.thinkingConfig").doesNotExist())
                .andRespond(withSuccess("{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"ok\"}]}}],"
                        + "\"usageMetadata\":{\"promptTokenCount\":9,\"candidatesTokenCount\":7}}", MediaType.APPLICATION_JSON));

        assertThat(call(AiProvider.GEMINI)).isEqualTo(new AiReply("ok", 9, 7));
    }

    private final List<String> deltas = new ArrayList<>();

    private AiReply stream(AiProvider provider) {
        AiReply reply = client().stream(new ChatPrompt("quy tắc", List.of(new Turn(true, "hỏi 1"), new Turn(false, "đáp 1"),
                new Turn(true, "hỏi 2"))), options(provider), deltas::add);
        server.verify();
        return reply;
    }

    private static DefaultResponseCreator sse(String... events) {
        return withSuccess(String.join("\n\n", events) + "\n\n", MediaType.TEXT_EVENT_STREAM);
    }

    @Test
    void openAiStream() {
        server.expect(requestTo("https://api.openai.com/v1/chat/completions"))
                .andExpect(jsonPath("$.stream").value(true))
                .andExpect(jsonPath("$.messages[0].role").value("system"))
                .andExpect(jsonPath("$.messages[2].role").value("assistant"))
                .andExpect(jsonPath("$.messages[3].content").value("hỏi 2"))
                .andRespond(sse("data: {\"choices\":[{\"delta\":{\"role\":\"assistant\",\"content\":\"\"}}]}",
                        "data: {\"choices\":[{\"delta\":{\"content\":\"Xin \"}}],\"usage\":null}",
                        "data: {\"choices\":[{\"delta\":{\"content\":\"chào\"}}]}",
                        "data: {\"choices\":[],\"usage\":{\"prompt_tokens\":9,\"completion_tokens\":7}}", "data: [DONE]"));

        assertThat(stream(AiProvider.OPENAI)).isEqualTo(new AiReply("Xin chào", 9, 7));
        assertThat(deltas).containsExactly("Xin ", "chào");
    }

    @Test
    void claudeStream() {
        server.expect(requestTo("https://api.anthropic.com/v1/messages"))
                .andExpect(jsonPath("$.system").value("quy tắc"))
                .andExpect(jsonPath("$.messages.length()").value(3))
                .andExpect(jsonPath("$.messages[0].role").value("user"))
                .andRespond(sse(
                        "event: message_start\ndata: {\"type\":\"message_start\",\"message\":{\"usage\":{\"input_tokens\":9,\"output_tokens\":1}}}",
                        "data: {\"type\":\"content_block_delta\",\"delta\":{\"type\":\"thinking_delta\",\"thinking\":\"hmm\"}}",
                        "data: {\"type\":\"content_block_delta\",\"delta\":{\"type\":\"text_delta\",\"text\":\"Xin \"}}",
                        "data: {\"type\":\"content_block_delta\",\"delta\":{\"type\":\"text_delta\",\"text\":\"chào\"}}",
                        "data: {\"type\":\"message_delta\",\"delta\":{\"stop_reason\":\"end_turn\"},\"usage\":{\"output_tokens\":7}}",
                        "data: {\"type\":\"message_stop\"}"));

        assertThat(stream(AiProvider.CLAUDE)).isEqualTo(new AiReply("Xin chào", 9, 7));
        assertThat(deltas).containsExactly("Xin ", "chào");
    }

    @Test
    void geminiStream() {
        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.1-flash-lite:streamGenerateContent?alt=sse"))
                .andExpect(jsonPath("$.systemInstruction.parts[0].text").value("quy tắc"))
                .andExpect(jsonPath("$.contents[1].role").value("model"))
                .andRespond(sse("data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"Xin \"}]}}],\"usageMetadata\":{\"promptTokenCount\":9}}",
                        "data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"chào\"}]}}],"
                                + "\"usageMetadata\":{\"promptTokenCount\":9,\"candidatesTokenCount\":7}}"));

        assertThat(stream(AiProvider.GEMINI)).isEqualTo(new AiReply("Xin chào", 9, 7));
        assertThat(deltas).containsExactly("Xin ", "chào");
    }

    @Test
    void streamReportsHttpErrorsAndErrorEvents() {
        server.expect(requestTo("https://api.anthropic.com/v1/messages"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED).body("invalid x-api-key"));
        assertThatThrownBy(() -> stream(AiProvider.CLAUDE)).hasMessageContaining("401").hasMessageContaining("invalid x-api-key");

        server.reset();
        server.expect(requestTo("https://api.anthropic.com/v1/messages"))
                .andRespond(sse("event: error\ndata: {\"type\":\"error\",\"error\":{\"type\":\"overloaded_error\",\"message\":\"Overloaded\"}}"));
        assertThatThrownBy(() -> stream(AiProvider.CLAUDE)).hasMessageContaining("Overloaded");
    }
}
