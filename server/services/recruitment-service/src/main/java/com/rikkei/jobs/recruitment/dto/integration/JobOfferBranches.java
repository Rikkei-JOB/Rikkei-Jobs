package com.rikkei.jobs.recruitment.dto.integration;

import java.util.List;
import java.util.UUID;

public record JobOfferBranches(UUID jobId, UUID companyId, UUID defaultBranchId, List<Branch> branches) {
    public record Branch(UUID id, String name, String address, String provinceCode, String city) {}
}
