package com.rikkei.jobs.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.ai.client.AiOptions;
import com.rikkei.jobs.ai.client.AiProviderCheck;
import com.rikkei.jobs.ai.config.AiKeyCrypto;
import com.rikkei.jobs.ai.config.AiProperties;
import com.rikkei.jobs.ai.config.AiProvider;
import com.rikkei.jobs.ai.repository.AiConfigRepository;
import com.rikkei.jobs.ai.service.AiConfigService;
import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import java.time.Clock;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** AI-05: quản trị tự gõ nhà cung cấp, địa chỉ, model, key; hỏi thử trước khi lưu; key mã hoá và không trả về. */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:aiprovider;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "app.jwt.secret=test_secret_test_secret_test_secret_test_secret",
    "app.ai.provider=mock",
    "app.ai.key-encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
})
@AutoConfigureMockMvc
class AiProviderConfigApiTest {

    private static final String KEY = "test-key-not-real-0001-a1B2";
    private static final String GEMINI = AiProvider.GEMINI.baseUrl();
    private static final String OTHER = "https://8.8.8.8/openai/v1";

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired AiConfigRepository rows;
    @Autowired AiConfigService service;
    @MockBean AiProviderCheck providerCheck;

    @BeforeEach
    void setUp() {
        rows.deleteAll();
    }

    private ResultActions save(String name, String url, String model, String key, int limit, boolean enabled) throws Exception {
        return mvc.perform(put("/admin/ai-config")
                .header("Authorization", "Bearer " + jwt.generateJwtToken(UUID.randomUUID(), Role.ADMIN, null))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"providerName\":\"" + name + "\",\"baseUrl\":\"" + url + "\",\"model\":\"" + model
                        + "\",\"apiKey\":\"" + key + "\",\"temperature\":0.5,\"maxTokens\":100,\"dailyLimitPerUser\":" + limit
                        + ",\"enabled\":" + enabled + "}"));
    }

    private AiOptions current() {
        return service.options(service.current());
    }

    @Test
    void savesCustomProviderWithEncryptedKeyThatIsNeverReturned() throws Exception {
        save(" Groq ", OTHER + "/", " org/m1 ", "  " + KEY + " ", 5, true)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.providerName").value("Groq"))
                .andExpect(jsonPath("$.baseUrl").value(OTHER))
                .andExpect(jsonPath("$.keyLast4").value("a1B2"))
                .andExpect(jsonPath("$.keyStorageReady").value(true))
                .andExpect(content().string(not(containsString(KEY))));

        AiOptions saved = new AiOptions(AiProvider.CUSTOM, OTHER, KEY, "org/m1", 0.5, 100);
        verify(providerCheck).requireUsable(saved);
        assertThat(current()).isEqualTo(saved);
        assertThat(saved.toString()).doesNotContain(KEY);
        assertThat(service.current().getKeyEncrypted()).doesNotContain(KEY);
    }

    @Test
    void blankKeyKeepsOldOneOnlyForTheSameAddress() throws Exception {
        save("Gemini", GEMINI, "m1", KEY, 5, true).andExpect(status().isOk());
        save("Gemini", GEMINI, "m2", "", 5, true).andExpect(status().isOk());
        assertThat(current().apiKey()).isEqualTo(KEY);

        save("Groq", OTHER, "m3", "", 5, true).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("Nhập API key")));
        assertThat(current().baseUrl()).isEqualTo(GEMINI);

        // Đang tắt thì lưu được khi chưa có key, nhưng key của hãng cũ không đi theo.
        save("Groq", OTHER, "m3", "", 5, false).andExpect(status().isOk()).andExpect(jsonPath("$.keyLast4").value(nullValue()));
        assertThat(current().apiKey()).isNull();
    }

    @Test
    void rejectedConfigIsNotSavedButAiCanStillBeTurnedOff() throws Exception {
        save("Gemini", GEMINI, "m1", KEY, 5, true).andExpect(status().isOk());
        doThrow(new BadRequestException("Không có mô hình")).when(providerCheck).requireUsable(any());

        save("Gemini", GEMINI, "linh-tinh", "", 9, true).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Không có mô hình"));
        save("Gemini", GEMINI, "m1", KEY + "-sai", 9, true).andExpect(status().isBadRequest());
        assertThat(current()).isEqualTo(new AiOptions(AiProvider.GEMINI, GEMINI, KEY, "m1", 0.5, 100));

        save("Gemini", GEMINI, "m1", "", 9, true).andExpect(status().isOk());
        save("Gemini", GEMINI, "m1", "", 9, false).andExpect(status().isOk());
        save("Gemini", GEMINI, "m1", "", 9, true).andExpect(status().isBadRequest());
    }

    @Test
    void invalidInputIs400() throws Exception {
        save("", GEMINI, "m", KEY, 5, true).andExpect(status().isBadRequest());
        save("Groq", "", "m", KEY, 5, true).andExpect(status().isBadRequest());
        save("Groq", "https://127.0.0.1/v1", "m", KEY, 5, true).andExpect(status().isBadRequest());
        save("Gemini", GEMINI, " ", KEY, 5, true).andExpect(status().isBadRequest());
        save("Gemini", GEMINI, "m", "ngan", 5, true).andExpect(status().isBadRequest());
        save("Gemini", GEMINI, "m", KEY + "\\r\\nX-Evil: 1", 5, true).andExpect(status().isBadRequest());
        verifyNoInteractions(providerCheck);
    }

    @Test
    void mockNeedsNothingAndDropsTheKey() throws Exception {
        save("Gemini", GEMINI, "m1", KEY, 5, true).andExpect(status().isOk());
        clearInvocations(providerCheck);
        save("mock", "", "", "", 5, true).andExpect(status().isOk())
                .andExpect(jsonPath("$.providerName").value("Mock"))
                .andExpect(jsonPath("$.model").value("mock"));
        verifyNoInteractions(providerCheck);
        assertThat(service.current().getKeyEncrypted()).isNull();
    }

    @Test
    void changedOrMissingEncryptionKeyMeansNoUsableKey() throws Exception {
        save("Gemini", GEMINI, "m1", KEY, 5, true).andExpect(status().isOk());
        for (String key : new String[] {"", Base64.getEncoder().encodeToString("another-key-with-32-bytes-length".getBytes())}) {
            AiConfigService other = new AiConfigService(rows, new AiProperties(), Clock.systemUTC(), new AiKeyCrypto(key), providerCheck);
            assertThat(other.options(other.current()).apiKey()).isNull();
            assertThat(other.usableKeyLast4(other.current())).isNull();
        }
        assertThatThrownBy(() -> new AiKeyCrypto("ngan")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void readingConfigNeedsLogin() throws Exception {
        mvc.perform(get("/admin/ai-config")).andExpect(status().isUnauthorized());
    }
}
