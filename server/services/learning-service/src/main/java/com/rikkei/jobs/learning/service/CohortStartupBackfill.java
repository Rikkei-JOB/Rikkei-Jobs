package com.rikkei.jobs.learning.service;

import jakarta.annotation.PreDestroy;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Bù bản sao cohort ngay khi service khởi động xong (không chờ job 02:00), bất đồng bộ.
 * Chỉ tạo bean khi cả {@code app.learning.refresh-enabled} và {@code app.learning.cohort-backfill-on-startup}
 * đúng bằng {@code true}; giá trị rỗng hoặc khác chữ {@code true} thì lặng lẽ tắt, không làm hỏng khởi động.
 * Nếu lần bù gặp lỗi (ngoại lệ, hoặc có người không gọi được profile-service) thì thử lại có giãn cách tăng dần.
 */
@Component
@Slf4j
@ConditionalOnProperty(prefix = "app.learning", name = {"refresh-enabled", "cohort-backfill-on-startup"},
        havingValue = "true")
public class CohortStartupBackfill {

    private final CohortSyncService cohortSyncService;
    private final ScheduledExecutorService scheduler;
    private final int retryMax;
    private final long retryDelaySeconds;

    @Autowired
    public CohortStartupBackfill(CohortSyncService cohortSyncService,
            @Value("${app.learning.cohort-backfill-retry-max:5}") int retryMax,
            @Value("${app.learning.cohort-backfill-retry-delay-seconds:30}") long retryDelaySeconds) {
        this(cohortSyncService, Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "cohort-startup-backfill");
            t.setDaemon(true);
            return t;
        }), retryMax, retryDelaySeconds);
    }

    public CohortStartupBackfill(CohortSyncService cohortSyncService, ScheduledExecutorService scheduler,
            int retryMax, long retryDelaySeconds) {
        this.cohortSyncService = cohortSyncService;
        this.scheduler = scheduler;
        this.retryMax = Math.max(0, retryMax);
        this.retryDelaySeconds = Math.max(1, retryDelaySeconds);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        scheduler.schedule(() -> run(0), 0, TimeUnit.SECONDS);
    }

    /** Một lượt bù; {@code retry} là số lần đã thử lại trước đó. */
    void run(int retry) {
        boolean failed;
        try {
            CohortBackfillResult result = cohortSyncService.backfill();
            log.info("Bù cohort khi khởi động: {} người được bù, {} người lỗi", result.synced(), result.failed());
            failed = result.failed() > 0;
        } catch (RuntimeException ex) {
            log.warn("Bù cohort khi khởi động thất bại: {}", ex.getClass().getSimpleName());
            failed = true;
        }
        if (!failed) {
            return;
        }
        if (retry >= retryMax) {
            log.warn("Bù cohort khi khởi động vẫn lỗi sau {} lần thử lại, dừng; job 02:00 sẽ bù tiếp", retryMax);
            return;
        }
        long delay = retryDelaySeconds << Math.min(retry, 20);
        log.warn("Sẽ thử bù cohort lại sau {} giây (lần thử lại {}/{})", delay, retry + 1, retryMax);
        try {
            scheduler.schedule(() -> run(retry + 1), delay, TimeUnit.SECONDS);
        } catch (java.util.concurrent.RejectedExecutionException ex) {
            log.info("Bỏ thử lại bù cohort vì service đang tắt");
        }
    }

    @PreDestroy
    public void shutdown() {
        scheduler.shutdownNow();
    }
}
