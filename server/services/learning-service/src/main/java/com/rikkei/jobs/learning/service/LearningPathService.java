package com.rikkei.jobs.learning.service;

import com.rikkei.jobs.learning.dto.response.LearningPathHistoryResponse;
import com.rikkei.jobs.learning.dto.response.LearningPathResponse;
import java.util.UUID;

/** Dịch vụ sinh lộ trình học cho ứng viên. */
public interface LearningPathService {

    /**
     * Sinh lộ trình học ACTIVE từ khoảng thiếu năng lực hiện tại của {@code userId}.
     * {@code authorization} là header Bearer chuyển tiếp tới profile-service.
     */
    LearningPathResponse create(UUID userId, String authorization);

    /**
     * Đọc lộ trình ACTIVE của {@code userId}: đồng bộ ghi danh với LMS (tốt nhất có thể), cập nhật trạng thái bước,
     * rồi tính độ sẵn sàng hiện tại, radar và kỹ năng chưa có bước. Lỗi LMS/profile không làm GET thất bại.
     * Ném {@code LEARNING_PATH_NOT_FOUND} nếu chưa có lộ trình ACTIVE.
     */
    LearningPathResponse get(UUID userId, String authorization);

    /**
     * Lịch sử lộ trình đã lưu trữ của {@code userId}, mới lưu trữ nhất trước (tối đa 50). Chỉ đọc DB, không gọi
     * dịch vụ ngoài; với mục tiêu là JD thì tên mục tiêu để {@code null}.
     */
    LearningPathHistoryResponse history(UUID userId);
}
