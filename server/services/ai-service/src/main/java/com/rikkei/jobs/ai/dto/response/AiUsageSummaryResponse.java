package com.rikkei.jobs.ai.dto.response;

import com.rikkei.jobs.ai.entity.AiFeature;
import java.time.LocalDate;
import java.util.List;

/**
 * Thống kê từ ai_logs trong khoảng [from, to] (giờ Việt Nam). byDay có đủ mọi ngày trong khoảng (ngày không có lượt
 * trả 0) để FE vẽ biểu đồ liền mạch; byFeature chỉ có tính năng đã được gọi.
 */
public record AiUsageSummaryResponse(LocalDate from, LocalDate to, Usage total, List<DayUsage> byDay,
        List<FeatureUsage> byFeature) {

    /** total = ok + error + blocked. */
    public record Usage(long total, long ok, long error, long blocked, long tokensIn, long tokensOut) {
    }

    public record DayUsage(LocalDate date, long total, long ok, long error, long blocked, long tokensIn,
            long tokensOut) {
    }

    public record FeatureUsage(AiFeature feature, long total, long ok, long error, long blocked, long tokensIn,
            long tokensOut) {
    }
}
