package com.rikkei.jobs.learning.service;

import com.rikkei.jobs.learning.repository.EnrollmentRepository;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Job hằng ngày đồng bộ ghi danh đang mở của mọi người dùng từ LMS, rồi bù cohort còn thiếu.
 * Lỗi của một người dùng không chặn những người còn lại. Tắt bằng {@code app.learning.refresh-enabled=false}.
 */
@Component
@Slf4j
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "app.learning", name = "refresh-enabled", havingValue = "true")
public class EnrollmentRefreshJob {

    private final EnrollmentRepository enrollmentRepository;
    private final EnrollmentRefreshService refreshService;
    private final CohortSyncService cohortSyncService;

    @Scheduled(cron = "${app.learning.refresh-cron}", zone = "Asia/Ho_Chi_Minh")
    public void scheduled() {
        runOnce();
    }

    /** Đồng bộ lần lượt từng người dùng có ghi danh mở; chỉ log userId, không log token hay nội dung phản hồi. */
    public void runOnce() {
        List<UUID> userIds = enrollmentRepository.findUserIdsWithOpenEnrollments();
        int ok = 0;
        int failed = 0;
        for (UUID userId : userIds) {
            try {
                refreshService.sync(userId);
                ok++;
            } catch (RuntimeException ex) {
                failed++;
                log.warn("Đồng bộ ghi danh của người dùng {} thất bại: {}", userId, ex.getClass().getSimpleName());
            }
        }
        log.info("Job đồng bộ ghi danh xong: {} người thành công, {} người lỗi", ok, failed);

        // Bù cohort cho mọi người có ghi danh mà chưa có bản sao, kể cả người đã COMPLETED; chạy độc lập với vòng trên.
        try {
            int filled = cohortSyncService.backfillMissing();
            log.info("Job bù cohort xong: {} người được bù", filled);
        } catch (RuntimeException ex) {
            log.warn("Bù cohort thất bại: {}", ex.getClass().getSimpleName());
        }
    }
}
