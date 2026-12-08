package com.rikkei.jobs.ai.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** POST /admin/ai-config/test-prompt: quản trị thử một prompt với cấu hình đang lưu. */
public record AiTestPromptRequest(
        @NotBlank(message = "Nhập prompt") @Size(max = 4000, message = "Prompt tối đa 4000 ký tự") String prompt) {
}
