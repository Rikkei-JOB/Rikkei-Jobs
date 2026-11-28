package com.rikkei.jobs.recruitment.service;

import com.rikkei.jobs.recruitment.dto.request.CreateInvitationRequest;
import com.rikkei.jobs.recruitment.dto.request.InvitabilityRequest;
import com.rikkei.jobs.recruitment.dto.response.InvitabilityResponse;
import com.rikkei.jobs.recruitment.dto.response.InvitationCreatedResponse;

public interface InvitationService {

    /** Nơi quyết định cuối cùng: kiểm lại mọi hạn mức rồi ghi lời mời, thông báo và outbox trong một transaction. */
    InvitationCreatedResponse create(CreateInvitationRequest request);

    /** Chỉ để vẽ giao diện HR. Hai HR bấm cùng lúc thì người sau vẫn nhận 409 ở create, và như vậy là đúng. */
    InvitabilityResponse invitability(InvitabilityRequest request);
}
