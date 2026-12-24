package com.rikkei.jobs.identity.dto.request;

import jakarta.validation.constraints.*;

public record EmployerProfile(
        @NotBlank @Size(max=255) String companyName,
        @Size(max=255) @Pattern(regexp="^$|^https?://[^\\s/]+(?:/\\S*)?$") String website,
        @NotBlank @Pattern(regexp="^\\+?[0-9]{9,15}$") String companyPhone,
        @Email @NotBlank @Size(max=255) String companyEmail,
        @NotBlank @Size(max=80) String companyType,
        @NotBlank @Size(max=100) String industry,
        @NotBlank @Size(max=255) String address,
        @NotBlank @Size(max=255) String fullName,
        @NotBlank @Pattern(regexp="NAM|NU") String gender,
        @NotBlank @Pattern(regexp="^\\+?[0-9]{9,15}$") String recruiterPhone) {}
