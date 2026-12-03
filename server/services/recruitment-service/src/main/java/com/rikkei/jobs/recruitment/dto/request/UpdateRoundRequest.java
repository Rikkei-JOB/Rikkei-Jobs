package com.rikkei.jobs.recruitment.dto.request;

import com.rikkei.jobs.recruitment.entity.InterviewRoundResult;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateRoundRequest(@NotNull InterviewRoundResult result, @Size(max = 2000) String note) {}
