package com.rikkei.jobs.profile.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

public final class InternshipProgressDtos {
    private InternshipProgressDtos() {}
    public record InternshipKey(@NotNull UUID userId, @NotBlank @Size(max=100) String batchId) {}
    public record Lookup(@NotNull @Size(max=100) List<@NotNull @Valid InternshipKey> items) {}
    public record Result(List<InternshipProgress> items) {}
    public record InternshipProgress(UUID userId, String batchId, String batchName, String mentorEmail,
        long acceptedTaskCount, BigDecimal provisionalScore, Instant syncedAt, boolean available) {}
}
