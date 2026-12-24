package com.rikkei.jobs.assessment.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Khung tự đánh giá kỹ năng trả về cho ứng viên kèm thông tin mục tiêu và thời điểm được gửi tiếp theo. */
public record SelfAssessmentTemplateResponse(
        UUID templateId,
        String name,
        @JsonProperty("isDefault") boolean isDefault,
        TargetInfo target,
        Instant nextAllowedAt,
        List<SkillItem> skills) {

    /** Thông tin mục tiêu nghề nghiệp hiện tại của ứng viên dùng để chọn khung. */
    public record TargetInfo(String type, String name) {
    }

    /** Một kỹ năng trong khung tự đánh giá sau khi đã gộp tiêu chí trùng kỹ năng. */
    public record SkillItem(UUID skillId, String code, String name, String description) {
    }
}
