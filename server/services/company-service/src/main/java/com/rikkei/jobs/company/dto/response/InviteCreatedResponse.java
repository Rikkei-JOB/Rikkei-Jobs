package com.rikkei.jobs.company.dto.response;

import java.util.UUID;

public record InviteCreatedResponse(UUID invitationId, String status) {}
