package com.rikkei.jobs.recruitment.dto;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.UUID;

public record CompanyInternDetailResponse(
    UUID placementId,
    UUID userId,
    String fullName,
    String jobTitle,
    String batchId,
    String progressStatus,
    JsonNode progress) {}
