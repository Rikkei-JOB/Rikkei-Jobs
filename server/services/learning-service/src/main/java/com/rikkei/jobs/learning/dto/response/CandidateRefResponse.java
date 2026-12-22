package com.rikkei.jobs.learning.dto.response;

import java.util.UUID;

/** Tham chiếu ngắn tới ứng viên: mã người dùng và họ tên. */
public record CandidateRefResponse(UUID userId, String fullName) {
}
