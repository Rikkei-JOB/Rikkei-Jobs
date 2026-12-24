package com.rikkei.jobs.ai.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Trống hoặc toàn dấu cách → 400 VALIDATION_ERROR, không gọi AI. */
public record PracticeAnswerRequest(@NotBlank(message = "Câu trả lời không được để trống.") @Size(max = 4000) String answer) {
}
