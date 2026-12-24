package com.rikkei.jobs.ai.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Một thẻ "Việc làm phù hợp với bạn". aiGenerated = true thì explanation do AI viết (FE gắn nhãn "Do AI tạo");
 * false là câu mặc định dựng từ dữ liệu khớp.
 */
public record JobRecommendationResponse(
        UUID jobId,
        String title,
        String companyName,
        String companyLogoUrl,
        String city,
        String workMode,
        LocalDate deadline,
        int score,
        List<String> metSkills,
        List<String> missingSkills,
        String explanation,
        boolean aiGenerated) {
}
