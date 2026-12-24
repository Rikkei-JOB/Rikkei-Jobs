package com.rikkei.jobs.recruitment.dto.response;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record InvitationPrefsResponse(Instant pausedUntil, List<String> levels,
                                      List<BlockedCompany> blockedCompanies) {
    public record BlockedCompany(UUID companyId, String companyName, Instant createdAt) {}
}
