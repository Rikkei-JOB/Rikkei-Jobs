package com.rikkei.jobs.recruitment.client;

import com.rikkei.jobs.recruitment.dto.integration.CompanyInterviewer;
import java.util.UUID;

public interface CompanyInterviewerClient {
    CompanyInterviewer resolve(UUID companyId, UUID interviewerId);
}
