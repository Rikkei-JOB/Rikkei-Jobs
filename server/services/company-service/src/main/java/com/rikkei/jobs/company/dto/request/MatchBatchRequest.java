package com.rikkei.jobs.company.dto.request;
import jakarta.validation.constraints.*;
import java.util.*;
public record MatchBatchRequest(@NotNull @Size(max=100) List<@NotNull UUID> userIds) {}
