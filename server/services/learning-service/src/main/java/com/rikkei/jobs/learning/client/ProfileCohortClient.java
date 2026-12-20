package com.rikkei.jobs.learning.client;

import java.util.Optional;
import java.util.UUID;

/** Lấy thông tin lớp, khoá của ứng viên từ profile-service bằng khoá nội bộ (không cần JWT của ứng viên). */
public interface ProfileCohortClient {

    /**
     * Tìm thông tin lớp, khoá của ứng viên.
     *
     * @param userId id ứng viên
     * @return thông tin lớp, khoá; rỗng khi ứng viên chưa có hồ sơ
     * @throws com.rikkei.jobs.learning.exception.LearningException {@code EXTERNAL_UNAVAILABLE} khi cấu hình thiếu hoặc profile-service lỗi
     */
    Optional<CohortInfo> find(UUID userId);
}
