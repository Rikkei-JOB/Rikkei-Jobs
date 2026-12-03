package com.rikkei.jobs.learning.client;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

/**
 * Client lấy điểm kỹ năng đã xác minh ({@code verified_score}) của ứng viên từ profile-service.
 * Không thử lại; mọi lỗi đều chuyển thành {@code LearningException(EXTERNAL_UNAVAILABLE)}.
 */
public interface ProfileSkillClient {

    /**
     * Gọi {@code GET /internal/profiles/{userId}/verified-skills}, trả bảng ánh xạ
     * {@code skillId -> verifiedScore} (rỗng nếu ứng viên chưa có điểm xác minh).
     * Không thử lại; mọi lỗi mạng, timeout, cấu hình hoặc dữ liệu sai đều ném
     * {@code LearningException(EXTERNAL_UNAVAILABLE)}.
     */
    Map<UUID, BigDecimal> verifiedScores(UUID userId, String authorization);
}
