package com.rikkei.jobs.company.service;

import com.rikkei.jobs.company.dto.response.InterviewBranchesResponse;
import com.rikkei.jobs.company.dto.response.JobOfferBranchesResponse;
import com.rikkei.jobs.company.dto.response.JobOfferLocationResponse;
import com.rikkei.jobs.company.dto.response.JobApplicationContextResponse;
import com.rikkei.jobs.company.dto.response.JobSkillsResponse;
import java.util.UUID;

/** Dữ liệu JD cho các service khác gọi nội bộ (UT-01, DT-01). */
public interface JobContextService {
    JobOfferLocationResponse offerLocation(UUID jobId, UUID companyId);

    JobOfferBranchesResponse offerBranches(UUID jobId, UUID companyId);

    /**
     * Các tỉnh của JD và chi nhánh ACTIVE của công ty nằm trong các tỉnh đó (UT-01 dựng danh sách chọn nơi phỏng vấn).
     * JD không tồn tại hoặc thuộc công ty khác thì ném ResourceNotFoundException; JD chưa có tỉnh trả hai mảng rỗng.
     */
    InterviewBranchesResponse interviewBranches(UUID jobId, UUID companyId);

    /** JD không tồn tại thì ném ResourceNotFoundException; identity lỗi thì CompanyException(EXTERNAL_UNAVAILABLE). */
    JobApplicationContextResponse applicationContext(UUID jobId);

    /**
     * Đọc danh sách kỹ năng yêu cầu của JD cho phân tích khoảng thiếu năng lực (DT-01).
     * Chỉ cho phép JD ở trạng thái APPROVED hoặc CLOSED (kể cả đã quá hạn nộp); không tồn tại hoặc ở trạng thái
     * khác thì ném ResourceNotFoundException.
     */
    JobSkillsResponse skillRequirements(UUID jobId);
}
