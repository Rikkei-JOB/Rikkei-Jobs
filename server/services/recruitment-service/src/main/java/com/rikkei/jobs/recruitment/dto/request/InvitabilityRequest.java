package com.rikkei.jobs.recruitment.dto.request;

import java.util.List;
import java.util.UUID;

/** Hỏi trước xem ai mời được, chỉ để vẽ giao diện. Không phải lời hứa: lúc mời thật vẫn kiểm lại. */
public record InvitabilityRequest(UUID companyId, UUID jobId, String jobLevel, List<UUID> userIds) {}
