package com.rikkei.jobs.recruitment.dto.response;

import com.rikkei.jobs.recruitment.entity.InterviewRoundResult;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record InterviewRoundResponse(UUID id, UUID applicationId, int roundNo, String name,
    String interviewerEmail, Instant scheduledAt, InterviewRoundResult result,
    BigDecimal score, String note, Instant createdAt, java.util.List<InterviewSlotResponse> slots, InterviewScheduleResponse schedule,UUID slotMutationId) {
    public InterviewRoundResponse(UUID id,UUID applicationId,int roundNo,String name,String interviewerEmail,Instant scheduledAt,InterviewRoundResult result,BigDecimal score,String note,Instant createdAt,java.util.List<InterviewSlotResponse> slots,InterviewScheduleResponse schedule) {
        this(id,applicationId,roundNo,name,interviewerEmail,scheduledAt,result,score,note,createdAt,slots,schedule,null);
    }
    public InterviewRoundResponse(UUID id,UUID applicationId,int roundNo,String name,String interviewerEmail,Instant scheduledAt,InterviewRoundResult result,BigDecimal score,String note,Instant createdAt) {
        this(id,applicationId,roundNo,name,interviewerEmail,scheduledAt,result,score,note,createdAt,java.util.List.of(),null,null);
    }
}
