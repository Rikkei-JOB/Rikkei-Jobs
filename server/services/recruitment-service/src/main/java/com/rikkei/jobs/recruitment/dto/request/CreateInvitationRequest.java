package com.rikkei.jobs.recruitment.dto.request;

import java.time.LocalDate;
import java.util.UUID;

/** Lời mời do company-service gửi sang: đã kèm sẵn ảnh chụp JD và điểm khớp đã tính. */
public record CreateInvitationRequest(UUID jobId, UUID userId, UUID companyId, String companyName,
                                      String jobTitle, String jobLevel, LocalDate jobDeadline,
                                      String message, int matchScore, UUID invitedBy) {}
