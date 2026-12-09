package com.rikkei.jobs.recruitment.client;

import java.util.UUID;
import com.rikkei.jobs.recruitment.dto.integration.JobOfferLocation;

public interface JobOfferLocationClient {
    JobOfferLocation getLocation(UUID jobId, UUID companyId);
}
