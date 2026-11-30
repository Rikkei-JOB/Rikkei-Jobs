package com.rikkei.jobs.recruitment.dto.request;

/** Từ chối một lời mời. Không bắt nêu lý do — nói "không" phải rẻ. */
public record DeclineInvitationRequest(boolean blockCompany) {}
