package com.rikkei.jobs.assessment.service;

import com.rikkei.jobs.assessment.dto.request.SubmitSelfAssessmentRequest;
import com.rikkei.jobs.assessment.dto.response.SelfAssessmentCreatedResponse;
import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;

/** Gửi bản tự đánh giá kỹ năng của ứng viên. */
public interface SelfAssessmentService {

    /**
     * Lưu bản tự đánh giá và ghi điểm sang profile-service trong cùng một transaction.
     *
     * @param principal người gọi (chủ sở hữu bản ghi)
     * @param bearerToken giá trị header Authorization, chuyển tiếp sang profile-service
     */
    SelfAssessmentCreatedResponse submit(
            AuthPrincipal principal, String bearerToken, SubmitSelfAssessmentRequest request);
}
