package com.rikkei.jobs.ai.service;

import com.rikkei.jobs.ai.client.AiClient;
import com.rikkei.jobs.ai.client.AiOptions;
import com.rikkei.jobs.ai.client.AiReply;
import com.rikkei.jobs.ai.client.ChatPrompt;
import com.rikkei.jobs.ai.client.MockAiClient;
import com.rikkei.jobs.ai.config.AiProvider;
import com.rikkei.jobs.ai.config.AiProperties;
import com.rikkei.jobs.ai.entity.AiCallStatus;
import com.rikkei.jobs.ai.entity.AiConfig;
import com.rikkei.jobs.ai.entity.AiFeature;
import com.rikkei.jobs.ai.entity.AiLog;
import com.rikkei.jobs.ai.exception.AiBlockedException;
import com.rikkei.jobs.ai.repository.AiLogRepository;
import com.rikkei.jobs.ai.service.AiResult.Outcome;
import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Predicate;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Cửa duy nhất để gọi AI. Mọi tính năng (AI-01..04) gọi qua đây, không gọi thẳng {@link AiClient}.
 * Mỗi lần gọi (AI-05): đọc ai_config → che dữ liệu cá nhân → AI tắt thì chặn → hết lượt thì chặn → gọi mô hình
 * với prompt đã che → ghi ai_logs (OK / ERROR / BLOCKED).
 *
 * <ul>
 *   <li>{@link #completeAsync}: cho tính năng có câu mặc định (AI-01). Không bao giờ ném lỗi, không OK thì Optional rỗng.</li>
 *   <li>{@link #call}: cho tính năng mà câu trả lời AI là toàn bộ kết quả (AI-02..04). Không OK thì ném
 *       {@link AiBlockedException}: 503 AI_DISABLED, 429 RATE_LIMITED hoặc 503 AI_UNAVAILABLE.</li>
 *   <li>{@link #stream}: cho trợ lý (AI-04), trả lời dần. Ném lỗi như {@link #call}.</li>
 * </ul>
 */
@Slf4j
@Service
public class AiService {

    private static final DateTimeFormatter RESET_TIME = DateTimeFormatter.ofPattern("HH:mm 'ngày' dd/MM/yyyy")
            .withZone(AiUsageService.ZONE);

    private final AiClient client;
    private final AiClient sampleClient = new MockAiClient();
    private final JdbcTemplate jdbc;
    private final boolean samplesEnabled;
    private final AiProperties props;
    private final AiConfigService configService;
    private final AiUsageService usageService;
    private final AiLogRepository logs;
    private final Clock clock;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public AiService(AiClient client, AiProperties props, AiConfigService configService, AiUsageService usageService,
            AiLogRepository logs, Clock clock, JdbcTemplate jdbc, @Value("${sample.data.enabled:false}") boolean samplesEnabled) {
        this.jdbc = jdbc;
        this.samplesEnabled = samplesEnabled;
        this.client = client;
        this.props = props;
        this.configService = configService;
        this.usageService = usageService;
        this.logs = logs;
        this.clock = clock;
    }

    private record Route(AiClient client, AiConfig config) {}

    // Resolve per request. Never mutate the managed ai_config entity.
    private Route route(UUID userId) {
        AiConfig current = configService.current();
        if (!samplesEnabled) return new Route(client, current);
        try {
            Boolean sample = jdbc.queryForObject("""
                    SELECT e.real_id IS NOT NULL OR u.email LIKE '%@sample.rikkeijobs.test'
                      FROM public.users u
                      LEFT JOIN sample_data.ai_delivery e ON e.real_id = CAST(u.id AS text)
                     WHERE u.id = ?
                    """, Boolean.class, userId);
            if (Boolean.FALSE.equals(sample)) return new Route(client, current);
            if (Boolean.TRUE.equals(sample)) {
                AiConfig config = new AiConfig(current.getId(), AiProvider.MOCK, AiProvider.MOCK.defaultModel(),
                        current.getTemperature(), current.getMaxTokens(), current.getDailyLimitPerUser(),
                        current.isEnabled(), current.getUpdatedBy(), current.getUpdatedAt());
                return new Route(sampleClient, config);
            }
        } catch (DataAccessException unavailable) {
            // A missing account or unreadable registry must never select a real provider.
        }
        return new Route(null, current);
    }

    /** Gọi bất đồng bộ để nơi gọi chạy nhiều prompt song song; mỗi lời gọi chờ tối đa timeout-seconds. */
    public CompletableFuture<Optional<String>> completeAsync(UUID userId, AiFeature feature, String prompt) {
        return callAsync(userId, feature, prompt).thenApply(r -> r.ok() ? Optional.of(r.text()) : Optional.empty());
    }

    /** Gọi đồng bộ; không OK thì ném {@link AiBlockedException} để controller trả đúng mã lỗi. */
    public AiResult call(UUID userId, AiFeature feature, String prompt) {
        AiResult r = callAsync(userId, feature, prompt).join();
        if (!r.ok()) {
            throw blockedException(r);
        }
        return r;
    }

    /** Câu trả lời của trợ lý. tokens null khi người dùng dừng giữa chừng hoặc hãng không báo. */
    public record StreamReply(String text, Integer tokens) {
    }

    /**
     * AI-04: trả lời dần. Mô hình chạy ở luồng riêng, onDelta chạy ở luồng gọi. onDelta trả false (người đọc đã ngắt) thì
     * huỷ mô hình và trả về phần đã giao được, có thể rỗng. Lỗi thì ném {@link AiBlockedException}, kể cả khi đã giao một phần.
     */
    public StreamReply stream(UUID userId, AiFeature feature, ChatPrompt prompt, Predicate<String> onDelta) {
        Route route = route(userId);
        AiConfig cfg = route.config();
        ChatPrompt masked = prompt.map(PiiMasker::mask);
        String logged = masked.asText();
        Optional<AiResult> blocked = blocked(userId, feature, route, logged);
        if (blocked.isPresent()) {
            throw blockedException(blocked.get());
        }

        long start = System.nanoTime();
        // Optional rỗng: mô hình đã trả lời xong hoặc lỗi.
        BlockingQueue<Optional<String>> deltas = new LinkedBlockingQueue<>();
        AiOptions options = options(cfg);
        Future<AiReply> model = executor.submit(() -> {
            try {
                return route.client().stream(masked, options, d -> deltas.add(Optional.of(d)));
            } finally {
                deltas.add(Optional.empty());
            }
        });
        StringBuilder delivered = new StringBuilder();
        try {
            long deadline = start + TimeUnit.SECONDS.toNanos(props.getChatTimeoutSeconds());
            while (true) {
                Optional<String> delta = deltas.poll(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
                if (delta == null) {
                    throw new TimeoutException("Quá " + props.getChatTimeoutSeconds() + " giây");
                }
                if (delta.isEmpty()) {
                    break;
                }
                if (!onDelta.test(delta.get())) {
                    persist(new AiLog(userId, feature, cfg.getProvider().name(), cfg.getModel(), logged,
                            PiiMasker.mask(delivered.toString()), null, null, elapsedMs(start), AiCallStatus.OK,
                            "Người dùng dừng giữa chừng", Instant.now(clock)));
                    return new StreamReply(delivered.toString().strip(), null);
                }
                delivered.append(delta.get());
            }
            AiReply reply = model.get();
            String text = delivered.toString().strip();
            if (text.isEmpty()) {
                throw new IllegalStateException("Mô hình trả về rỗng");
            }
            saveOk(userId, feature, cfg, logged, reply, text, elapsedMs(start));
            return new StreamReply(text, reply.tokensOut());
        } catch (Exception e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            String reason = rootMessage(e);
            log.warn("AI lỗi khi trả lời dần: {}", reason);
            save(userId, feature, cfg, logged, elapsedMs(start), AiCallStatus.ERROR, reason);
            throw blockedException(new AiResult(Outcome.ERROR, null, logged, reason));
        } finally {
            model.cancel(true);
        }
    }

    private AiBlockedException blockedException(AiResult r) {
        return switch (r.outcome()) {
            case DISABLED -> new AiBlockedException(HttpStatus.SERVICE_UNAVAILABLE, "AI_DISABLED", r.message());
            case RATE_LIMITED -> new AiBlockedException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", r.message(),
                    Map.of("resetAt", usageService.resetAt()));
            case ERROR -> new AiBlockedException(HttpStatus.SERVICE_UNAVAILABLE, "AI_UNAVAILABLE",
                    "AI đang gặp sự cố, vui lòng thử lại sau.");
            case OK -> throw new IllegalArgumentException("Lời gọi thành công không phải lỗi");
        };
    }

    public CompletableFuture<AiResult> callAsync(UUID userId, AiFeature feature, String prompt) {
        Route route = route(userId);
        AiConfig cfg = route.config();
        String masked = PiiMasker.mask(prompt);
        Optional<AiResult> blocked = blocked(userId, feature, route, masked);
        if (blocked.isPresent()) {
            return CompletableFuture.completedFuture(blocked.get());
        }

        log.info("AI prompt [provider={}, feature={}]", cfg.getProvider(), feature);
        AiOptions options = options(cfg);
        long start = System.nanoTime();
        return CompletableFuture.supplyAsync(() -> route.client().complete(masked, options), executor)
                .orTimeout(props.getTimeoutSeconds(), TimeUnit.SECONDS)
                .handle((reply, error) -> {
                    int ms = elapsedMs(start);
                    String text = reply == null || reply.text() == null ? null : reply.text().trim();
                    if (error != null || text == null || text.isEmpty()) {
                        String reason = error != null ? rootMessage(error) : "Mô hình trả về rỗng";
                        log.warn("AI lỗi sau {} ms, dùng câu mặc định: {}", ms, reason);
                        save(userId, feature, cfg, masked, ms, AiCallStatus.ERROR, reason);
                        return new AiResult(Outcome.ERROR, null, masked, reason);
                    }
                    log.info("AI trả lời sau {} ms", ms);
                    saveOk(userId, feature, cfg, masked, reply, text, ms);
                    return new AiResult(Outcome.OK, text, masked, null);
                });
    }

    /** AI tắt hoặc hết lượt thì ghi BLOCKED và trả lý do; rỗng nghĩa là đã giữ một lượt, được gọi mô hình. */
    private Optional<AiResult> blocked(UUID userId, AiFeature feature, Route route, String masked) {
        AiConfig cfg = route.config();
        if (route.client() == null) {
            String reason = "Không xác định được nhà cung cấp AI.";
            save(userId, feature, cfg, masked, null, AiCallStatus.BLOCKED, reason);
            return Optional.of(new AiResult(Outcome.ERROR, null, masked, reason));
        }
        if (!cfg.isEnabled()) {
            save(userId, feature, cfg, masked, null, AiCallStatus.BLOCKED, "AI đang tắt");
            return Optional.of(new AiResult(Outcome.DISABLED, null, masked, AiBlockedException.DISABLED_MESSAGE));
        }
        int limit = cfg.getDailyLimitPerUser();
        if (!usageService.tryConsume(userId, limit)) {
            save(userId, feature, cfg, masked, null, AiCallStatus.BLOCKED, "Vượt hạn mức " + limit + " lượt/ngày");
            return Optional.of(new AiResult(Outcome.RATE_LIMITED, null, masked, "Bạn đã dùng hết " + limit
                    + " lượt AI hôm nay. Lượt mới có từ " + RESET_TIME.format(usageService.resetAt()) + "."));
        }
        return Optional.empty();
    }

    private static AiOptions options(AiConfig cfg) {
        return new AiOptions(cfg.getProvider(), cfg.getModel(), cfg.getTemperature().doubleValue(), cfg.getMaxTokens());
    }

    private static int elapsedMs(long start) {
        return (int) TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
    }

    private void saveOk(UUID userId, AiFeature feature, AiConfig cfg, String masked, AiReply reply, String text, int ms) {
        persist(new AiLog(userId, feature, cfg.getProvider().name(), cfg.getModel(), masked, PiiMasker.mask(text),
                reply.tokensIn(), reply.tokensOut(), ms, AiCallStatus.OK, null, Instant.now(clock)));
    }

    private void save(UUID userId, AiFeature feature, AiConfig cfg, String masked, Integer ms, AiCallStatus status,
            String reason) {
        persist(new AiLog(userId, feature, cfg.getProvider().name(), cfg.getModel(), masked, null, null, null, ms,
                status, PiiMasker.mask(reason), Instant.now(clock)));
    }

    /** Ghi nhật ký hỏng không được làm hỏng tính năng. */
    private void persist(AiLog entry) {
        try {
            logs.save(entry);
        } catch (RuntimeException e) {
            log.error("Không ghi được ai_logs: {}", e.getMessage());
        }
    }

    private static String rootMessage(Throwable e) {
        Throwable t = e;
        while (t.getCause() != null) {
            t = t.getCause();
        }
        return t.getClass().getSimpleName() + ": " + t.getMessage();
    }
}
