package com.rikkei.jobs.learning.service;

import com.rikkei.jobs.learning.dto.response.GapAnalysisResponse;
import com.rikkei.jobs.learning.dto.response.GapDetail;
import java.util.UUID;

/** Dịch vụ phân tích khoảng thiếu năng lực của ứng viên so với mục tiêu nghề nghiệp. */
public interface GapAnalysisService {

    /**
     * Phân tích khoảng thiếu của ứng viên {@code userId}. Nếu {@code previewJobId} khác null thì xem thử theo JD đó
     * (không đổi mục tiêu đã lưu), ngược lại dùng mục tiêu đã lưu. {@code authorization} là header Bearer chuyển tiếp
     * tới profile-service.
     */
    GapAnalysisResponse analyze(UUID userId, String authorization, UUID previewJobId);

    /**
     * Như {@link #analyze} với mục tiêu đã lưu, nhưng trả thêm radar gồm cả kỹ năng đã đạt ({@code gap = 0})
     * và danh mục kỹ năng đã dùng để các bước sau tái sử dụng.
     */
    GapDetail analyzeDetailed(UUID userId, String authorization);
}
