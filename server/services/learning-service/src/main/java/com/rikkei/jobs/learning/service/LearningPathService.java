package com.rikkei.jobs.learning.service;

import com.rikkei.jobs.learning.dto.response.LearningPathResponse;
import java.util.UUID;

/** Dịch vụ sinh lộ trình học cho ứng viên. */
public interface LearningPathService {

    /**
     * Sinh lộ trình học ACTIVE từ khoảng thiếu năng lực hiện tại của {@code userId}.
     * {@code authorization} là header Bearer chuyển tiếp tới profile-service.
     */
    LearningPathResponse create(UUID userId, String authorization);
}
