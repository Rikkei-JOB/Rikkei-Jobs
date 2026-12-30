package com.rikkei.jobs.ai.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rikkei.jobs.ai.config.AiProvider;
import com.rikkei.jobs.common.config.exception.BadRequestException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Dùng IP trực tiếp để test không cần mạng. */
class AiBaseUrlTest {

    @ParameterizedTest(name = "{0} → {1} {2}")
    @CsvSource({
        "https://api.openai.com/v1/, OPENAI, https://api.openai.com/v1",
        "https://API.openai.com, OPENAI, https://api.openai.com/v1",
        "https://generativelanguage.googleapis.com/v1beta/openai, GEMINI, https://generativelanguage.googleapis.com/v1beta",
        "https://api.anthropic.com/v1, CLAUDE, https://api.anthropic.com/v1",
        "https://8.8.8.8/openai/v1/chat/completions, CUSTOM, https://8.8.8.8/openai/v1"
    })
    void recognizesProvider(String input, AiProvider provider, String url) {
        assertThat(AiBaseUrl.parse(input)).isEqualTo(new AiBaseUrl(provider, url));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "api.groq.com", "http://8.8.8.8/v1", "https://user:pw@8.8.8.8/v1", "https://8.8.8.8/v1?x=1",
        "https://8.8.8.8/{model}", "https://localhost/v1", "https://127.0.0.1/v1", "https://10.0.0.5", "https://192.168.1.2/v1",
        "https://172.16.0.1", "https://169.254.169.254/latest", "https://100.64.0.1", "https://0.0.0.0", "file:///etc/passwd"})
    void rejectsUnsafeOrMalformed(String input) {
        assertThatThrownBy(() -> AiBaseUrl.parse(input)).isInstanceOf(BadRequestException.class);
    }
}
