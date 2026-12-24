package com.rikkei.jobs.recruitment.service;

import com.rikkei.jobs.recruitment.dto.request.CreateInvitationRequest;
import com.rikkei.jobs.recruitment.dto.request.InvitabilityRequest;
import com.rikkei.jobs.recruitment.dto.request.UpdateInvitationPrefsRequest;
import com.rikkei.jobs.recruitment.dto.response.InvitabilityResponse;
import com.rikkei.jobs.recruitment.dto.response.InvitationCreatedResponse;
import com.rikkei.jobs.recruitment.dto.response.InvitationFeedResponse;
import com.rikkei.jobs.recruitment.dto.response.InvitationPrefsResponse;
import java.util.UUID;

public interface InvitationService {

    /** Nơi quyết định cuối cùng: kiểm lại mọi hạn mức rồi ghi lời mời, thông báo và outbox trong một transaction. */
    InvitationCreatedResponse create(CreateInvitationRequest request);

    /** Chỉ để vẽ giao diện HR. Hai HR bấm cùng lúc thì người sau vẫn nhận 409 ở create, và như vậy là đúng. */
    InvitabilityResponse invitability(InvitabilityRequest request);

    InvitationFeedResponse listMine(UUID userId, String status, int page, int size);

    /** Từ chối một lời mời; {@code blockCompany} đóng luôn kênh của cả công ty đó. */
    void decline(UUID userId, UUID invitationId, boolean blockCompany);

    InvitationPrefsResponse prefs(UUID userId);

    InvitationPrefsResponse updatePrefs(UUID userId, UpdateInvitationPrefsRequest request);

    void unblock(UUID userId, UUID companyId);
}
