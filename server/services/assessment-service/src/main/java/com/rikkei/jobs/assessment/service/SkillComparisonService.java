package com.rikkei.jobs.assessment.service;

import com.rikkei.jobs.assessment.dto.response.SkillComparisonItem;
import java.util.List;

/** So sánh điểm tự đánh giá của ứng viên với điểm đo đã xác minh cho từng kỹ năng. */
public interface SkillComparisonService {

    /**
     * Lấy danh sách so sánh điểm tự đánh giá và điểm đo của ứng viên đang đăng nhập.
     *
     * @param bearerToken giá trị header {@code Authorization}, chuyển tiếp nguyên văn sang profile-service
     * @return danh sách các kỹ năng đã có điểm tự đánh giá theo đúng thứ tự profile-service trả về
     */
    List<SkillComparisonItem> compare(String bearerToken);
}
