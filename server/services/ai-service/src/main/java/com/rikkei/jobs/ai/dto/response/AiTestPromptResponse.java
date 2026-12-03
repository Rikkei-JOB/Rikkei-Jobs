package com.rikkei.jobs.ai.dto.response;

/** maskedPrompt: đúng bản đã gửi mô hình và ghi nhật ký. */
public record AiTestPromptResponse(String maskedPrompt, String response) {
}
