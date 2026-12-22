package com.rikkei.jobs.learning.service;

import com.rikkei.jobs.learning.dto.response.LearningPathResponse;
import java.util.UUID;

/** Cán bộ xem lộ trình học ACTIVE đã lưu của một ứng viên; chỉ đọc, không có tác dụng phụ. */
public interface StaffLearningPathService {

    /**
     * @throws com.rikkei.jobs.common.config.exception.ResourceNotFoundException khi ứng viên chưa có lộ trình ACTIVE
     */
    LearningPathResponse get(UUID userId);
}
