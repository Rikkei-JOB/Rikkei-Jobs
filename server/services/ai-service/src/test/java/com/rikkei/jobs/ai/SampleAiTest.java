package com.rikkei.jobs.ai;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.rikkei.jobs.ai.client.*;
import com.rikkei.jobs.ai.config.*;
import com.rikkei.jobs.ai.entity.*;
import com.rikkei.jobs.ai.exception.AiBlockedException;
import com.rikkei.jobs.ai.repository.AiLogRepository;
import com.rikkei.jobs.ai.service.*;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class SampleAiTest {
    private final UUID user = UUID.randomUUID();
    private final AiClient realAi = mock(AiClient.class);
    private final AiConfigService configs = mock(AiConfigService.class);
    private final AiUsageService usage = mock(AiUsageService.class);
    private final AiLogRepository logs = mock(AiLogRepository.class);
    private final AiConfig config = new AiConfig((short) 1, AiProvider.OPENAI, "Configured",
            "https://example.test", "encrypted", "1234", "model", BigDecimal.ONE,
            100, 5, true, null, Instant.EPOCH);
    private final JdbcTemplate jdbc = new JdbcTemplate(new DriverManagerDataSource(
            "jdbc:h2:mem:" + user + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1"));
    private final ChatPrompt prompt = new ChatPrompt("system", List.of(new ChatPrompt.Turn(true, "CV")));
    private final AiService ai = service(true);

    private AiService service(boolean enabled) {
        return new AiService(realAi, new AiProperties(), configs, usage, logs, Clock.systemUTC(), jdbc, enabled);
    }

    @BeforeEach
    void setup() {
        when(configs.current()).thenReturn(config);
        when(usage.tryConsume(user, 5)).thenReturn(true);
        jdbc.execute("CREATE SCHEMA sample_data");
        jdbc.execute("CREATE TABLE sample_data.ai_delivery(real_id text)");
        jdbc.execute("CREATE TABLE public.users(id uuid, email text)");
        jdbc.update("INSERT INTO public.users VALUES (?, 'candidate@sample.rikkeijobs.test')", user);
        jdbc.update("INSERT INTO sample_data.ai_delivery VALUES (?)", user.toString());
    }

    @Test
    void isolatesAllEntryPointsAndAuditsActualProvider() {
        assertEquals(MockAiClient.RESPONSE, ai.call(user, AiFeature.CV, "cv@example.test").text());
        assertEquals(MockAiClient.RESPONSE, ai.completeAsync(user, AiFeature.RECOMMEND, "hello").join().orElseThrow());
        assertTrue(ai.stream(user, AiFeature.CHAT, prompt, chunk -> true).text().startsWith("[Mock]"));
        verifyNoInteractions(realAi);
        verify(usage, times(3)).tryConsume(user, 5);
        verify(logs, times(3)).save(argThat(log -> log.getStatus() == AiCallStatus.OK
                && AiProvider.MOCK.label().equals(log.getProvider()) && !log.getPromptMasked().contains("cv@example.test")));
        verify(configs, times(3)).options(argThat(c -> c.getProvider() == AiProvider.MOCK
                && c.getBaseUrl() == null && c.getKeyEncrypted() == null && c.getKeyLast4() == null));
        assertEquals(AiProvider.OPENAI, config.getProvider());
        assertEquals("Configured", config.getProviderName());
        assertEquals("model", config.getModel());
    }

    @Test
    void respectsDisableAndQuota() {
        config.setEnabled(false);
        assertThrows(AiBlockedException.class, () -> ai.call(user, AiFeature.CV, "hello"));
        config.setEnabled(true);
        when(usage.tryConsume(user, 5)).thenReturn(false);
        when(usage.resetAt()).thenReturn(Instant.EPOCH);
        assertTrue(ai.completeAsync(user, AiFeature.RECOMMEND, "hello").join().isEmpty());
        verify(logs, times(2)).save(argThat(log -> log.getStatus() == AiCallStatus.BLOCKED));
        verifyNoInteractions(realAi);
    }

    @Test
    void unavailableRegistryFailsClosedForEveryEntryPoint() {
        jdbc.execute("DROP TABLE sample_data.ai_delivery");
        assertThrows(AiBlockedException.class, () -> ai.call(user, AiFeature.CV, "hello"));
        assertTrue(ai.completeAsync(user, AiFeature.RECOMMEND, "hello").join().isEmpty());
        assertThrows(AiBlockedException.class, () -> ai.stream(user, AiFeature.CHAT, prompt, chunk -> true));
        verifyNoInteractions(realAi);
        verifyNoInteractions(usage);
    }

    @Test
    void normalAccountAndDisabledFeatureKeepProvider() {
        when(realAi.complete(anyString(), any())).thenReturn(new AiReply("normal", 1, 1));
        service(false).call(user, AiFeature.CV, "hello");
        jdbc.update("DELETE FROM sample_data.ai_delivery");
        jdbc.update("UPDATE public.users SET email='team@example.test'");
        assertEquals("normal", ai.call(user, AiFeature.CV, "hello").text());
        verify(realAi, times(2)).complete(anyString(), any());
    }
}
