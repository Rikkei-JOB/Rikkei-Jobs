package com.rikkei.jobs.company.client;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * DN-03: company hỏi recruitment "ứng viên này có được phép làm phiền không".
 *
 * <p>Mọi hạn mức bảo vệ ứng viên (chặn công ty, tạm nghỉ, cấp độ, trần hộp lời mời, nguội 30 ngày) đều là
 * phép đếm trên bảng lời mời của recruitment, nên chúng sống ở đó chứ không ở đây.
 */
public interface InvitationClient {

    record CreateRequest(UUID jobId, UUID userId, UUID companyId, String companyName, String jobTitle,
                         String jobLevel, LocalDate jobDeadline, String message, int matchScore,
                         UUID invitedBy) {}

    record Created(UUID invitationId, String status) {}

    record InvitabilityRequest(UUID companyId, UUID jobId, String jobLevel, List<UUID> userIds) {}

    /** {@code reason}: null, NOT_ACCEPTING hoặc ALREADY_INVITED — không bao giờ nhiều hơn thế. */
    record Invitability(boolean invitable, String reason) {}

    Created create(CreateRequest request, String authorization);

    Map<UUID, Invitability> invitability(InvitabilityRequest request, String authorization);
}
