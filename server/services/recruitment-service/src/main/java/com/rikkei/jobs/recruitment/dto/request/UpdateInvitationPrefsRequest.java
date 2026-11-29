package com.rikkei.jobs.recruitment.dto.request;

import java.time.Instant;
import java.util.List;

/** {@code levels} rỗng nghĩa là nhận mọi cấp độ. {@code pausedUntil} null nghĩa là không tạm nghỉ. */
public record UpdateInvitationPrefsRequest(Instant pausedUntil, List<String> levels) {}
