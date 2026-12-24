package com.rikkei.jobs.ai.dto.request;

import com.rikkei.jobs.ai.entity.AiDraft;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/** projectId bắt buộc khi section = PROJECT, bỏ trống khi SUMMARY. jobId: JD muốn nhắm tới (tuỳ chọn). */
public record AiWriteRequest(@NotNull AiDraft.Section section, UUID projectId, UUID jobId) {
}
