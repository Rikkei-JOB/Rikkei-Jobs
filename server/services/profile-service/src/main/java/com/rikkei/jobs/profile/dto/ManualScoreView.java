package com.rikkei.jobs.profile.dto;

import java.math.BigDecimal;
import java.time.Instant;

/** Điểm admin chỉnh tay đang hiệu lực của một kỹ năng. */
public record ManualScoreView(BigDecimal score, String reason, Instant createdAt) { }
