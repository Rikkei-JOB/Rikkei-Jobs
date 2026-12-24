package com.rikkei.jobs.company.dto.response;

import java.util.List;
import java.util.UUID;

/** Danh sách kỹ năng yêu cầu của JD cho learning-service (DT-01); chỉ trả về với JD APPROVED hoặc CLOSED. */
public record JobSkillsResponse(UUID jobId, String title, String status, List<SkillRequirement> skills) {

    /** Một kỹ năng yêu cầu của JD: required là cờ bắt buộc, minScore là mức điểm yêu cầu. */
    public record SkillRequirement(UUID skillId, boolean required, int minScore) {
    }
}
