package com.rikkei.jobs.assessment.client;

import java.util.List;
import java.util.UUID;

/** Đọc danh mục kỹ năng và ghi điểm tự đánh giá của ứng viên sang profile-service. */
public interface ProfileSkillClient {

    /**
     * Lấy toàn bộ danh mục kỹ năng công khai từ profile-service (gồm cả kỹ năng đã ngừng kích hoạt).
     *
     * @return danh sách kỹ năng trong danh mục
     * @throws com.rikkei.jobs.assessment.config.ExternalUnavailableException khi profile-service lỗi,
     *     quá thời gian chờ hoặc trả dữ liệu sai định dạng
     */
    List<SkillRef> listSkills();

    /**
     * Ghi gộp điểm tự đánh giá của ứng viên sang endpoint nội bộ của profile-service.
     *
     * @param userId định danh ứng viên (khớp {@code sub} trong JWT)
     * @param items danh sách điểm tự đánh giá theo từng kỹ năng
     * @param bearerToken giá trị header {@code Authorization} của ứng viên, chuyển tiếp nguyên văn
     * @throws com.rikkei.jobs.common.config.exception.BadRequestException khi profile-service từ chối
     *     dữ liệu (4xx ngoại trừ 401/403)
     * @throws com.rikkei.jobs.assessment.config.ExternalUnavailableException khi thiếu khoá nội bộ,
     *     lệch cấu hình xác thực (401/403), lỗi 5xx hoặc lỗi kết nối/timeout
     */
    void mergeSelfScores(UUID userId, List<SelfScoreItem> items, String bearerToken);

    /**
     * Thông tin rút gọn của một kỹ năng từ danh mục profile-service.
     *
     * @param id định danh kỹ năng
     * @param code mã kỹ năng chuẩn hoá
     * @param name tên hiển thị của kỹ năng
     * @param active trạng thái đang hoạt động của kỹ năng
     */
    record SkillRef(UUID id, String code, String name, boolean active) {}

    /**
     * Một mục điểm tự đánh giá gửi sang profile-service.
     *
     * @param skillId định danh kỹ năng
     * @param score điểm tự đánh giá nguyên từ 0 đến 100
     */
    record SelfScoreItem(UUID skillId, int score) {}
}
