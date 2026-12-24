package com.rikkei.jobs.ai.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * questionId (chỉ INTERVIEW): câu hỏi đang hiện trên màn hình của người trả lời. Khác câu hiện tại thì 409, để câu trả lời
 * gửi lại sau khi mất mạng không bị chấm nhầm cho câu kế. Bỏ trống thì chấm cho câu hiện tại.
 */
public record ChatMessageRequest(@NotBlank(message = "Tin nhắn không được để trống.") @Size(max = 4000) String content,
                                 UUID questionId) {
}
