package com.rikkei.jobs.company.dto.response;

import java.util.List;
import java.util.UUID;

public record JobOfferBranchesResponse(UUID jobId, UUID companyId, UUID defaultBranchId,
                                       List<InterviewBranchItem> branches) {}
