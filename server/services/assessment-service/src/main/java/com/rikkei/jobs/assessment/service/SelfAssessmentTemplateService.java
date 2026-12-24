package com.rikkei.jobs.assessment.service;

import com.rikkei.jobs.assessment.dto.response.SelfAssessmentTemplateResponse;
import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;

/** Chọn khung tự đánh giá theo mục tiêu nghề nghiệp của ứng viên. */
public interface SelfAssessmentTemplateService {

    /**
     * @param principal người gọi (ứng viên)
     * @param bearerToken giá trị header Authorization, chuyển tiếp sang learning-service
     */
    SelfAssessmentTemplateResponse getTemplate(AuthPrincipal principal, String bearerToken);
}
