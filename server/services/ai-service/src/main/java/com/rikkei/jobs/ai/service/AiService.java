package com.rikkei.jobs.ai.service;

import com.rikkei.jobs.ai.client.AiClient;
import com.rikkei.jobs.ai.config.AiProperties;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Cửa duy nhất để gọi AI. Mọi tính năng (AI-01..04) gọi qua đây, không gọi thẳng {@link AiClient};
 * AI-05 thêm che dữ liệu, hạn mức và nhật ký vào chính class này.
 * Không bao giờ ném lỗi: AI lỗi hoặc quá hạn thì trả Optional rỗng để nơi gọi dùng câu mặc định.
 */
@Slf4j
@Service
public class AiService {

    private final AiClient client;
    private final AiProperties props;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public AiService(AiClient client, AiProperties props) {
        this.client = client;
        this.props = props;
    }

    /** Gọi bất đồng bộ để nơi gọi chạy nhiều prompt song song; mỗi lời gọi chờ tối đa timeout-seconds. */
    public CompletableFuture<Optional<String>> completeAsync(String prompt) {
        log.info("AI prompt [provider={}]: {}", props.getProvider(), prompt);
        long start = System.nanoTime();
        return CompletableFuture.supplyAsync(() -> client.complete(prompt), executor)
                .orTimeout(props.getTimeoutSeconds(), TimeUnit.SECONDS)
                .handle((text, error) -> {
                    long ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
                    if (error != null) {
                        log.warn("AI lỗi sau {} ms, dùng câu mặc định: {}", ms, rootMessage(error));
                        return Optional.<String>empty();
                    }
                    log.info("AI trả lời sau {} ms", ms);
                    return Optional.ofNullable(text).filter(t -> !t.isBlank());
                });
    }

    public Optional<String> complete(String prompt) {
        return completeAsync(prompt).join();
    }

    private static String rootMessage(Throwable e) {
        Throwable t = e;
        while (t.getCause() != null) {
            t = t.getCause();
        }
        return t.getClass().getSimpleName() + ": " + t.getMessage();
    }
}
