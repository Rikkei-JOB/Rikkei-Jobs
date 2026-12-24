package com.rikkei.jobs.learning.service;

import com.rikkei.jobs.learning.dto.request.SetTargetRequest;
import com.rikkei.jobs.learning.dto.response.TargetResponse;
import java.util.UUID;

/** Dịch vụ quản lý mục tiêu nghề nghiệp (vị trí mẫu hoặc JD) của ứng viên. */
public interface CandidateTargetService {

    /** Đặt hoặc ghi đè mục tiêu nghề nghiệp cho ứng viên {@code userId} theo vị trí mẫu hoặc JD. */
    TargetResponse setTarget(UUID userId, SetTargetRequest request);

    /** Lấy mục tiêu nghề nghiệp hiện tại của ứng viên {@code userId}; ném lỗi {@code TARGET_NOT_SET} nếu chưa chọn. */
    TargetResponse currentTarget(UUID userId);
}
