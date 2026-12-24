package com.rikkei.jobs.company.dto.response;

import java.util.List;
import java.util.UUID;

/** Các tỉnh của JD (theo thứ tự danh mục) và chi nhánh ACTIVE của công ty trong các tỉnh đó. */
public record InterviewBranchesResponse(UUID jobId, UUID companyId, List<ProvinceResponse> provinces,
                                        List<InterviewBranchItem> branches) {}
