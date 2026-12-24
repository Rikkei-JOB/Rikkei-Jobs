package com.rikkei.jobs.recruitment.dto.response;

import java.util.List;
import java.util.UUID;

public record OfferLocationResponse(UUID defaultBranchId, List<Branch> branches, String blockedReason) {
    public record Branch(UUID id, String name, String address, String city) {}
}
