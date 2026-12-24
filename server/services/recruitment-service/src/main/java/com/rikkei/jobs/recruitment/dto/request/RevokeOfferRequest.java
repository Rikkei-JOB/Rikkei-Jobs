package com.rikkei.jobs.recruitment.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record RevokeOfferRequest(@NotNull UUID offerId, @NotBlank @Size(max = 1000) String reason) {}
