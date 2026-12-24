package com.rikkei.jobs.company.dto.response;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record CompanyInterviewerResponse(UUID id, String fullName, @NotBlank @Email @Size(max = 320) String email) {}
