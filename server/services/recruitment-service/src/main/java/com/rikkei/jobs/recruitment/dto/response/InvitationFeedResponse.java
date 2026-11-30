package com.rikkei.jobs.recruitment.dto.response;

import java.util.List;

/** {@code pendingCount} để giao diện biết hộp lời mời còn chỗ hay đã đầy. */
public record InvitationFeedResponse(List<InvitationItemResponse> items, long total, int page, int size,
                                     long pendingCount) {}
