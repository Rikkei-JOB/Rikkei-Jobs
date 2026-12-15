package com.rikkei.jobs.company.dto.response;

import java.util.UUID;

/** Một chi nhánh ACTIVE nằm trong tỉnh của JD, dùng để chọn nơi phỏng vấn. */
public record InterviewBranchItem(UUID id, String name, String address, String provinceCode, String city) {}
