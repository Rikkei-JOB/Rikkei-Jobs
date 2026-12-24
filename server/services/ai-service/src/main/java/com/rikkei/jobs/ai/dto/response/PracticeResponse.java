package com.rikkei.jobs.ai.dto.response;

import com.rikkei.jobs.ai.entity.InterviewPractice;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** questions rỗng ở danh sách lịch sử, đủ 5 câu ở chi tiết. overallScore và summary có khi status = DONE. */
public record PracticeResponse(UUID id, UUID jobId, String jobTitle, InterviewPractice.Status status,
                               BigDecimal overallScore, String summary, Instant createdAt,
                               List<PracticeQuestionResponse> questions) {

    public static PracticeResponse of(InterviewPractice p, List<PracticeQuestionResponse> questions) {
        return new PracticeResponse(p.getId(), p.getJobId(), p.getJobTitle(), p.getStatus(), p.getOverallScore(),
                p.getSummary(), p.getCreatedAt(), questions);
    }
}
