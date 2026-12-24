package com.rikkei.jobs.company.dto.response;

import com.rikkei.jobs.company.entity.BranchStatus;
import java.time.Instant;
import java.util.UUID;

/** Thông tin chi nhánh công ty trả về cho HR. */
public record BranchResponse(
        UUID id,
        String name,
        String city,
        String provinceCode,
        String address,
        BranchStatus status,
        Instant createdAt,
        Instant updatedAt) {
}
