package com.rikkei.jobs.company.mapper;

import com.rikkei.jobs.company.dto.response.BranchResponse;
import com.rikkei.jobs.company.entity.CompanyBranch;
import org.springframework.stereotype.Component;

@Component
public class BranchMapper {

    public BranchResponse toResponse(CompanyBranch branch) {
        return new BranchResponse(
                branch.getId(),
                branch.getName(),
                branch.getCity(),
                branch.getProvinceCode(),
                branch.getAddress(),
                branch.getStatus(),
                branch.getCreatedAt(),
                branch.getUpdatedAt());
    }
}
