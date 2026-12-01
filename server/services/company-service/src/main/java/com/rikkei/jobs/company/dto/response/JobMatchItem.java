package com.rikkei.jobs.company.dto.response;

import com.rikkei.jobs.company.dto.response.MatchResponse.SkillMatchResponse;
import com.rikkei.jobs.company.entity.WorkMode;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Một JD trong danh sách xếp hạng theo điểm khớp (AI-01). {@code fingerprint} đổi khi kỹ năng JD hoặc điểm đã xác
 * thực của ứng viên đổi; ai-service dùng nó để biết lời giải thích đã lưu còn đúng không.
 */
public record JobMatchItem(
        UUID jobId,
        String title,
        String city,
        WorkMode workMode,
        LocalDate deadline,
        PublicCompanySummary company,
        int score,
        boolean belowMinimum,
        List<SkillMatchResponse> met,
        List<SkillMatchResponse> missing,
        String fingerprint) {
}
