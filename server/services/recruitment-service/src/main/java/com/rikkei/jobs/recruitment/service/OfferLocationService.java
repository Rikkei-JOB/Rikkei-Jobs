package com.rikkei.jobs.recruitment.service;

import java.util.UUID;
import com.rikkei.jobs.recruitment.client.JobOfferLocationClient;
import com.rikkei.jobs.recruitment.config.RecruitmentDependencyException;
import com.rikkei.jobs.recruitment.dto.response.OfferLocationResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service @RequiredArgsConstructor
public class OfferLocationService {
    private final JobOfferLocationClient locations;

    public OfferLocationResponse resolve(UUID jobId, UUID companyId) {
        var value = locations.getLocation(jobId, companyId);
        if (value == null || !jobId.equals(value.jobId()) || !companyId.equals(value.companyId())) throw invalidResponse();
        if (value.branchId() == null) {
            return new OfferLocationResponse(null, "JD chưa có chi nhánh. Vui lòng cập nhật chi nhánh cho JD trước khi gửi offer.");
        }
        if (blank(value.branchName()) || blank(value.address()) || blank(value.city())
            || !("ACTIVE".equals(value.branchStatus()) || "INACTIVE".equals(value.branchStatus()))) throw invalidResponse();
        String text = value.branchName().strip() + " — " + value.address().strip() + ", " + value.city().strip();
        if (text.length() > 700) throw invalidResponse();
        return new OfferLocationResponse(text, "ACTIVE".equals(value.branchStatus()) ? null
            : "Chi nhánh đã ngừng hoạt động. Vui lòng cập nhật chi nhánh cho JD trước khi gửi offer.");
    }

    private static boolean blank(String value) { return value == null || value.isBlank(); }
    private static RecruitmentDependencyException invalidResponse() {
        return new RecruitmentDependencyException(502, "INVALID_DEPENDENCY_RESPONSE", "Thông tin địa điểm từ dịch vụ JD không hợp lệ. Vui lòng thử lại.");
    }
}
