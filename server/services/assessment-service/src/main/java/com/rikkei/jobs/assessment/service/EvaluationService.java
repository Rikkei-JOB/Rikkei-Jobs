package com.rikkei.jobs.assessment.service;

import com.rikkei.jobs.assessment.dto.request.CreateEvaluationRequest;
import com.rikkei.jobs.assessment.dto.response.EvaluationResponse;
import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import java.util.UUID;

/** Dịch vụ quản lý phiếu đánh giá năng lực ứng viên của mentor. */
public interface EvaluationService {

    /** Tạo phiếu đánh giá nháp (DRAFT) cho ứng viên theo mẫu phiếu. */
    EvaluationResponse create(CreateEvaluationRequest request, AuthPrincipal principal);

    /** Xem chi tiết một phiếu đánh giá; MENTOR chỉ xem được phiếu do chính mình tạo. */
    EvaluationResponse get(UUID id, AuthPrincipal principal);
}
