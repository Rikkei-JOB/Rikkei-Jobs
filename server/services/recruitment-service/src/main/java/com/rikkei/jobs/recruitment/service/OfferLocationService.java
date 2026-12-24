package com.rikkei.jobs.recruitment.service;

import com.rikkei.jobs.common.config.exception.ConflictException;
import com.rikkei.jobs.recruitment.client.JobOfferLocationClient;
import com.rikkei.jobs.recruitment.config.RecruitmentDependencyException;
import com.rikkei.jobs.recruitment.dto.integration.JobOfferBranches;
import com.rikkei.jobs.recruitment.dto.response.OfferLocationResponse;
import java.util.HashSet;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class OfferLocationService {
    private final JobOfferLocationClient locations;

    public OfferLocationResponse options(UUID jobId, UUID companyId) {
        var value = locations.getBranches(jobId, companyId);
        if (value == null || !jobId.equals(value.jobId()) || !companyId.equals(value.companyId()) || value.branches() == null) {
            throw invalidResponse();
        }
        var ids = new HashSet<UUID>();
        var branches = value.branches().stream().map(branch -> {
            var option = option(branch);
            if (!ids.add(option.id())) {
                throw invalidResponse();
            }
            return option;
        }).toList();
        if (value.defaultBranchId() != null && !ids.contains(value.defaultBranchId())) {
            throw invalidResponse();
        }
        String blockedReason = branches.isEmpty() ? "JD chưa có chi nhánh đang hoạt động trong các tỉnh đã chọn." : null;
        return new OfferLocationResponse(value.defaultBranchId(), branches, blockedReason);
    }

    public String resolve(UUID jobId, UUID companyId, UUID branchId) {
        var branch = options(jobId, companyId).branches().stream()
            .filter(option -> option.id().equals(branchId)).findFirst()
            .orElseThrow(() -> new ConflictException("Chi nhánh đã chọn không còn hợp lệ. Vui lòng chọn lại."));
        return format(branch);
    }

    private static OfferLocationResponse.Branch option(JobOfferBranches.Branch branch) {
        if (branch == null || branch.id() == null || blank(branch.name()) || blank(branch.address())
                || blank(branch.city()) || blank(branch.provinceCode())) {
            throw invalidResponse();
        }
        var option = new OfferLocationResponse.Branch(branch.id(), branch.name().strip(), branch.address().strip(), branch.city().strip());
        if (format(option).length() > 700) {
            throw invalidResponse();
        }
        return option;
    }

    private static String format(OfferLocationResponse.Branch branch) {
        return branch.name() + " — " + branch.address() + ", " + branch.city();
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static RecruitmentDependencyException invalidResponse() {
        return new RecruitmentDependencyException(502, "INVALID_DEPENDENCY_RESPONSE", "Thông tin địa điểm từ dịch vụ JD không hợp lệ. Vui lòng thử lại.");
    }
}
