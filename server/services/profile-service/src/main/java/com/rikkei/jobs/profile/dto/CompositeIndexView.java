package com.rikkei.jobs.profile.dto;

import com.rikkei.jobs.profile.entity.SkillLevel;

import java.math.BigDecimal;

/**
 * Chỉ số năng lực chung của ứng viên theo vị trí mục tiêu (DG-03).
 *
 * @param score       điểm trung bình các kỹ năng của vị trí mục tiêu (làm tròn 6 chữ số thập phân),
 *                    hoặc {@code null} khi không tính được
 * @param level       bậc năng lực tương ứng (xét trên giá trị chưa làm tròn), hoặc {@code null} khi không có điểm
 * @param targetName  tên vị trí mục tiêu, hoặc {@code null} khi chưa chọn mục tiêu, mục tiêu là tin tuyển dụng
 *                    hoặc dịch vụ không khả dụng
 * @param reason      lý do không có điểm: {@code "NO_TARGET"}, {@code "JOB_TARGET"}, {@code "NO_SKILLS"} hoặc {@code null}
 * @param unavailable {@code true} khi không đọc được mục tiêu từ learning-service
 */
public record CompositeIndexView(
        BigDecimal score,
        SkillLevel level,
        String targetName,
        String reason,
        boolean unavailable) {
}
