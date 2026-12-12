package com.rikkei.jobs.recruitment.dto;
import java.util.UUID;
import com.fasterxml.jackson.databind.JsonNode;
public record CompanyInternDetailResponse(UUID placementId,UUID userId,String fullName,String jobTitle,String batchId,String progressStatus,JsonNode progress){}

