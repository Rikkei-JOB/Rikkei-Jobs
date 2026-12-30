package com.rikkei.jobs.ai.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.ai.client.AiProviderCheck.Outcome;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;

/** Phân loại lỗi của ba hãng thành sai key, sai model, hết hạn mức hay mất kết nối. */
class AiProviderCheckTest {

    @ParameterizedTest(name = "{0} {1} → {2}")
    @CsvSource({
        "401, invalid_api_key, BAD_KEY",
        "400, API_KEY_INVALID, BAD_KEY",
        "403, PERMISSION_DENIED, BAD_KEY",
        "403, model_not_found, BAD_MODEL",
        "404, not_found_error, BAD_MODEL",
        "400, invalid_request_error, REJECTED",
        "429, insufficient_quota, QUOTA",
        "503, overloaded, UNREACHABLE"
    })
    void classifiesHttpErrors(int status, String body, Outcome expected) {
        assertThat(AiProviderCheck.outcomeOf(new RestClientResponseException("x", status, "x", null,
                body.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8))).isEqualTo(expected);
    }

    @Test
    void networkErrorIsUnreachableAndEmptyAnswerIsRejected() {
        assertThat(AiProviderCheck.outcomeOf(new ResourceAccessException("timeout"))).isEqualTo(Outcome.UNREACHABLE);
        assertThat(AiProviderCheck.outcomeOf(new IllegalStateException("GEMINI trả về rỗng"))).isEqualTo(Outcome.REJECTED);
    }
}
