package com.rikkei.jobs.company.service.impl;

import com.rikkei.jobs.company.entity.JobView;
import com.rikkei.jobs.company.repository.JobViewRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Ghi một lượt xem chi tiết JD vào {@code job_views}, được dùng bởi {@code PublicJobServiceImpl.get}.
 * Chạy trong transaction riêng ({@code REQUIRES_NEW}) và không bao giờ ném lỗi để trang chi tiết JD
 * không bao giờ hỏng khi việc ghi lượt xem gặp sự cố.
 */
@Slf4j
@Component
public class JobViewRecorder {

    private final JobViewRepository views;
    private final TransactionTemplate template;
    private final Clock clock;

    public JobViewRecorder(JobViewRepository views, PlatformTransactionManager txManager, Clock clock) {
        this.views = views;
        this.clock = clock;
        this.template = new TransactionTemplate(txManager);
        this.template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** Ghi một dòng lượt xem ({@code userId} có thể null với khách); mọi lỗi chỉ ghi cảnh báo. */
    public void record(UUID jobId, UUID userId) {
        try {
            template.executeWithoutResult(status -> views.save(new JobView(jobId, userId, Instant.now(clock))));
        } catch (RuntimeException e) {
            log.warn("Không ghi được lượt xem JD {}: {}", jobId, e.getMessage());
        }
    }
}
