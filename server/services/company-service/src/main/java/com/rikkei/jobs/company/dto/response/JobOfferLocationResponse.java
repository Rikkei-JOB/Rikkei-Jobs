package com.rikkei.jobs.company.dto.response;

import java.util.UUID;

public record JobOfferLocationResponse(UUID jobId, UUID companyId, UUID branchId,
    String branchName, String address, String city, String branchStatus) {}
