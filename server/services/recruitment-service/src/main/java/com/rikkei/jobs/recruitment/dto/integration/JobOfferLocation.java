package com.rikkei.jobs.recruitment.dto.integration;

import java.util.UUID;

public record JobOfferLocation(UUID jobId, UUID companyId, UUID branchId,
    String branchName, String address, String city, String branchStatus) {}
