package com.rikkei.jobs.learning.client;

import java.util.UUID;

/**
 * Client lấy yêu cầu kỹ năng của một JD từ company-service.
 * Không thử lại; JD không tồn tại hoặc chưa duyệt ném {@code ResourceNotFoundException},
 * mọi lỗi khác chuyển thành {@code LearningException(EXTERNAL_UNAVAILABLE)}.
 */
public interface JobSkillClient {

    /**
     * Gọi {@code GET /internal/jobs/{jobId}/skills} bằng {@code X-Internal-Key} (không gửi JWT),
     * ánh xạ {@code required -> mandatory} và {@code minScore -> required}.
     * Ném {@code ResourceNotFoundException} khi phản hồi 404; mọi lỗi khác ném
     * {@code LearningException(EXTERNAL_UNAVAILABLE)}.
     */
    JobRequirements jobRequirements(UUID jobId);
}
