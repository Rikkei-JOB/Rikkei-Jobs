package com.rikkei.jobs.learning.client;

import java.util.UUID;

/** Ghi bằng chứng khoá học đã hoàn thành sang profile-service bằng khoá nội bộ (không cần JWT của ứng viên). */
public interface ProfileEvidenceClient {

    /**
     * Ghi một bằng chứng khoá học cho ứng viên.
     *
     * @param userId   id ứng viên
     * @param evidence bằng chứng cần ghi
     * @return kết quả ghi, gồm điểm xác minh hiện tại của kỹ năng (có thể {@code null})
     * @throws com.rikkei.jobs.learning.exception.LearningException {@code EXTERNAL_UNAVAILABLE} khi đầu vào sai hoặc profile-service lỗi
     */
    CourseEvidenceResult write(UUID userId, CourseEvidence evidence);
}
