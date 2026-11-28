package com.rikkei.jobs.company.service;

import com.rikkei.jobs.common.dto.response.PageResponse;
import com.rikkei.jobs.company.dto.response.ShortlistEntryResponse;
import java.util.UUID;

public interface ShortlistService {

    /** Thêm ứng viên vào danh sách quan tâm của JD. Công ty LOCKED không ghi được. */
    void add(UUID hrUserId, UUID jobId, UUID candidateId);

    /** Idempotent: gỡ một ứng viên không có trong danh sách vẫn trả 204. */
    void remove(UUID hrUserId, UUID jobId, UUID candidateId);

    PageResponse<ShortlistEntryResponse> list(UUID hrUserId, UUID jobId, int page, int size);
}
