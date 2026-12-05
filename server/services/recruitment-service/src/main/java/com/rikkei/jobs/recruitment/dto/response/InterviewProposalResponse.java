package com.rikkei.jobs.recruitment.dto.response;
import java.util.*;
import java.time.*;
public record InterviewProposalResponse(UUID proposalId, UUID roundId, List<InterviewSlotResponse> slots,UUID mutationId) {
    public InterviewProposalResponse(UUID proposalId,UUID roundId,List<InterviewSlotResponse> slots) {this(proposalId,roundId,slots,null);}
}
