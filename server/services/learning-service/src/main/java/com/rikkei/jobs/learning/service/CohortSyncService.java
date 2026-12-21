package com.rikkei.jobs.learning.service;

import java.util.UUID;

/** Đồng bộ bản sao cohort (tên, lớp, khoá) của ứng viên từ profile-service về learning-service. */
public interface CohortSyncService {

    /**
     * Đồng bộ cohort của một ứng viên. Lỗi từ profile-service được để nổi lên cho nơi gọi xử lý.
     *
     * @param userId id ứng viên
     */
    void sync(UUID userId);

    /**
     * Bù bản sao cho mọi ứng viên đã ghi danh nhưng chưa có bản sao; lỗi của từng người không chặn người khác.
     *
     * @return số ứng viên đồng bộ được
     */
    default int backfillMissing() {
        return backfill().synced();
    }

    /**
     * Như {@link #backfillMissing()} nhưng báo thêm số người bị lỗi, để nơi gọi biết có nên thử lại.
     *
     * @return số người bù được và số người lỗi
     */
    CohortBackfillResult backfill();
}
