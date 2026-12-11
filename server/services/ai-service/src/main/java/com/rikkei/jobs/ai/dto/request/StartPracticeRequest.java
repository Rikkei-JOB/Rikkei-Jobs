package com.rikkei.jobs.ai.dto.request;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record StartPracticeRequest(@NotNull UUID jobId) {
}
