package com.rikkei.jobs.company.dto.response;

import java.time.Instant;
import java.util.UUID;

/** Dòng danh sách quan tâm ở dạng tối giản. Task 7 nâng GET lên thẻ ứng viên đầy đủ có điểm khớp. */
public record ShortlistEntryResponse(UUID userId, String note, Instant createdAt) {}
