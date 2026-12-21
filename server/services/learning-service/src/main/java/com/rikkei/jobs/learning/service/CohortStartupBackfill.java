package com.rikkei.jobs.learning.service;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Bù bản sao cohort một lần, bất đồng bộ, ngay khi service khởi động xong (không chờ job 02:00).
 * Chạy khi {@code app.learning.refresh-enabled=true} và {@code app.learning.cohort-backfill-on-startup=true}.
 * Lỗi chỉ được log cảnh báo, không ảnh hưởng việc khởi động.
 */
@Component
@Slf4j
@ConditionalOnExpression("${app.learning.refresh-enabled:false} and ${app.learning.cohort-backfill-on-startup:true}")
public class CohortStartupBackfill {

    private final CohortSyncService cohortSyncService;
    private final ExecutorService executor;

    @Autowired
    public CohortStartupBackfill(CohortSyncService cohortSyncService) {
        this(cohortSyncService, Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "cohort-startup-backfill");
            t.setDaemon(true);
            return t;
        }));
    }

    public CohortStartupBackfill(CohortSyncService cohortSyncService, ExecutorService executor) {
        this.cohortSyncService = cohortSyncService;
        this.executor = executor;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        executor.execute(this::run);
    }

    void run() {
        try {
            int filled = cohortSyncService.backfillMissing();
            log.info("Bù cohort khi khởi động xong: {} người được bù", filled);
        } catch (RuntimeException ex) {
            log.warn("Bù cohort khi khởi động thất bại: {}", ex.getClass().getSimpleName());
        }
    }

    @PreDestroy
    void shutdown() {
        executor.shutdown();
    }
}
