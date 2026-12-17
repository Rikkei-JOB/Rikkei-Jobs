package com.rikkei.jobs.profile.service.badge;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * Dữ liệu đầu vào đã tổng hợp của một ứng viên để đánh giá điều kiện đạt huy hiệu (DG-03).
 *
 * @param skills ánh xạ từ mã kỹ năng viết hoa sang điểm xác thực và số nguồn bằng chứng
 * @param internshipFinalScores danh sách điểm tổng kết các kỳ thực tập IOC (thang 0..10)
 */
public record BadgeFacts(Map<String, SkillFact> skills, List<BigDecimal> internshipFinalScores) {

    /**
     * Số liệu đã xác thực của một kỹ năng dùng khi xét huy hiệu.
     *
     * @param verifiedScore điểm xác thực hiện hiệu lực (kể cả điểm chỉnh tay); có thể {@code null}
     * @param sourceCount số nguồn khác nhau có bằng chứng xác thực (không tính {@code SELF})
     */
    public record SkillFact(BigDecimal verifiedScore, int sourceCount) {
    }
}
