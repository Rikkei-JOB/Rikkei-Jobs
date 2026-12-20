package com.rikkei.jobs.recruitment.client;

import java.util.UUID;
import com.rikkei.jobs.recruitment.dto.integration.JobOfferBranches;

public interface JobOfferLocationClient {
    JobOfferBranches getBranches(UUID jobId, UUID companyId);
}
