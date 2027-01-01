package com.rikkei.jobs.assessment.service;

import com.rikkei.jobs.assessment.dto.request.CreateEvaluationRequest;
import com.rikkei.jobs.assessment.dto.request.UpdateEvaluationRequest;
import com.rikkei.jobs.assessment.dto.response.EvaluationResponse;
import com.rikkei.jobs.assessment.dto.response.ProfileEvaluationResponse;
import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import java.util.List;
import java.util.UUID;

/** Dịch vụ quản lý phiếu đánh giá năng lực ứng viên của mentor. */
public interface EvaluationService {

    /** Tạo phiếu đánh giá nháp (DRAFT) cho ứng viên theo mẫu phiếu. */
    EvaluationResponse create(CreateEvaluationRequest request, AuthPrincipal principal);

    /** Mở việc DG-04, cho mentor chọn mẫu cho phiếu khi đợt chưa cấu hình mẫu. */
    EvaluationResponse createForTask(CreateEvaluationRequest request, AuthPrincipal principal);

    /** Cập nhật phiếu đánh giá nháp (DRAFT) do chính mentor gọi tạo; thay toàn bộ tập điểm và nhận xét chung. */
    EvaluationResponse update(UUID id, UpdateEvaluationRequest request, AuthPrincipal principal);

    /** Hủy bản nháp: xóa phiếu DRAFT của chính mentor cùng điểm, việc đánh giá trở về TODO. */
    void discardDraft(UUID id, AuthPrincipal principal);

    /**
     * Hủy đánh giá thực tập, kể cả khi chưa có phiếu. Phiếu nháp nếu có thì giữ nguyên nội dung và thành CANCELLED.
     *
     * @param batchId mã đợt nội bộ (evaluation_batch_id)
     */
    void cancelTask(UUID userId, UUID batchId, String reason, AuthPrincipal principal);

    /** Xem chi tiết một phiếu đánh giá; MENTOR chỉ xem được phiếu do chính mình tạo. */
    EvaluationResponse get(UUID id, AuthPrincipal principal);

    /**
     * Gửi phiếu: chốt SUBMITTED và ghi bằng chứng kỹ năng sang profile-service trước khi commit.
     *
     * @param authorizationHeader header Authorization của mentor, chuyển tiếp nguyên văn sang profile-service
     */
    EvaluationResponse submit(UUID id, AuthPrincipal principal, String authorizationHeader);

    /**
     * Phiếu SUBMITTED của một ứng viên: chính chủ, STAFF/ADMIN, hoặc HR khi hồ sơ PUBLIC; còn lại 404.
     *
     * @param authorizationHeader header Authorization của người gọi, chuyển tiếp khi kiểm tra hồ sơ công khai
     */
    List<ProfileEvaluationResponse> listProfileEvaluations(
            UUID userId, AuthPrincipal principal, String authorizationHeader);
}
