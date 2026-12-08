package com.rikkei.jobs.ai.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.rikkei.jobs.ai.config.AiProvider;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** Dạng request/response của model mặc định từng hãng, không cần API key. */
class HttpAiClientTest {

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

    private AiReply call(AiProvider provider) {
        HttpAiClient client = new HttpAiClient(provider, "key", Duration.ofSeconds(1));
        ReflectionTestUtils.setField(client, "restClient", builder.build());
        AiReply reply = client.complete("prompt", new AiOptions(provider, provider.defaultModel(), 0.7, 300));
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
        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash-lite:generateContent"))
                .andExpect(jsonPath("$.generationConfig.maxOutputTokens").value(2348))
                .andExpect(jsonPath("$.generationConfig.thinkingConfig").doesNotExist())
                .andRespond(withSuccess("{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"ok\"}]}}],"
                        + "\"usageMetadata\":{\"promptTokenCount\":9,\"candidatesTokenCount\":7}}", MediaType.APPLICATION_JSON));

        assertThat(call(AiProvider.GEMINI)).isEqualTo(new AiReply("ok", 9, 7));
    }
}
