package com.rikkei.jobs.assessment.service;

import com.rikkei.jobs.assessment.dto.request.CreateEvaluationRequest;
import com.rikkei.jobs.assessment.dto.request.UpdateEvaluationRequest;
import com.rikkei.jobs.assessment.dto.response.EvaluationResponse;
import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import java.util.UUID;

/** Dịch vụ quản lý phiếu đánh giá năng lực ứng viên của mentor. */
public interface EvaluationService {

    /** Tạo phiếu đánh giá nháp (DRAFT) cho ứng viên theo mẫu phiếu. */
    EvaluationResponse create(CreateEvaluationRequest request, AuthPrincipal principal);

    /** Cập nhật phiếu đánh giá nháp (DRAFT) do chính mentor gọi tạo; thay toàn bộ tập điểm và nhận xét chung. */
    EvaluationResponse update(UUID id, UpdateEvaluationRequest request, AuthPrincipal principal);

    /** Xem chi tiết một phiếu đánh giá; MENTOR chỉ xem được phiếu do chính mình tạo. */
    EvaluationResponse get(UUID id, AuthPrincipal principal);

    /**
     * Gửi phiếu: chốt SUBMITTED và ghi bằng chứng kỹ năng sang profile-service trước khi commit.
     *
     * @param authorizationHeader header Authorization của mentor, chuyển tiếp nguyên văn sang profile-service
     */
    EvaluationResponse submit(UUID id, AuthPrincipal principal, String authorizationHeader);
}
