package com.rikkei.jobs.assessment.service;

import com.rikkei.jobs.assessment.dto.response.TemplateResponse;
import com.rikkei.jobs.assessment.entity.EvaluationContext;
import java.util.List;

/** Dịch vụ truy vấn mẫu phiếu đánh giá cho mentor. */
public interface TemplateService {

    /**
     * Lấy danh sách mẫu phiếu đánh giá đang hoạt động, lọc tuỳ chọn theo vị trí và bối cảnh.
     */
    List<TemplateResponse> listTemplates(String position, EvaluationContext context);
}
