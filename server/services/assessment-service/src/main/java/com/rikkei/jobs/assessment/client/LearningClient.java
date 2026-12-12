package com.rikkei.jobs.assessment.client;

import java.util.Optional;

/** Lấy mục tiêu nghề nghiệp đã chọn của ứng viên từ learning-service để chọn khung tự đánh giá. */
public interface LearningClient {

    /**
     * Truy vấn mục tiêu hiện tại của ứng viên.
     *
     * @param bearerToken giá trị header Authorization của người gọi, chuyển tiếp nguyên văn
     * @return mục tiêu đã chọn; rỗng khi ứng viên chưa chọn mục tiêu hoặc learning-service gặp lỗi
     */
    Optional<LearningTarget> currentTarget(String bearerToken);

    /**
     * Mục tiêu nghề nghiệp của ứng viên.
     *
     * @param type loại mục tiêu ({@code POSITION} hoặc {@code JOB})
     * @param name tên vị trí mục tiêu hoặc tiêu đề JD (có thể {@code null} khi JD không còn hợp lệ)
     * @param positionCode mã vị trí mục tiêu; {@code null} khi {@code type} là {@code JOB} hoặc không tra được mã
     */
    record LearningTarget(String type, String name, String positionCode) {}
}
