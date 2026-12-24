package com.rikkei.jobs.company.service.impl;

import com.rikkei.jobs.common.config.exception.ConflictException;
import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.company.config.exception.CompanyErrorCode;
import com.rikkei.jobs.company.config.exception.CompanyException;
import com.rikkei.jobs.company.config.exception.JobValidationException;
import com.rikkei.jobs.company.dto.request.BranchRequest;
import com.rikkei.jobs.company.dto.response.BranchResponse;
import com.rikkei.jobs.company.entity.BranchStatus;
import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyBranch;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.mapper.BranchMapper;
import com.rikkei.jobs.company.repository.CompanyBranchRepository;
import com.rikkei.jobs.company.service.BranchService;
import com.rikkei.jobs.company.service.CompanyService;
import com.rikkei.jobs.company.service.ProvinceService;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class BranchServiceImpl implements BranchService {

    private static final String BRANCH_NOT_FOUND = "Không tìm thấy chi nhánh";
    private static final String DUPLICATE_BRANCH_NAME = "Tên chi nhánh đã tồn tại";

    private final CompanyService companyService;
    private final CompanyBranchRepository branchRepository;
    private final BranchMapper branchMapper;
    private final ProvinceService provinceService;

    @Override
    @Transactional(readOnly = true)
    public List<BranchResponse> list(UUID hrUserId, BranchStatus status) {
        Company company = companyService.findMine(hrUserId);
        List<CompanyBranch> branches = status == null
                ? branchRepository.findByCompanyIdOrderByStatusAscNameLowerAsc(company.getId())
                : branchRepository.findByCompanyIdAndStatusOrderByNameLowerAsc(company.getId(), status);
        return branches.stream().map(branchMapper::toResponse).toList();
    }

    @Override
    @Transactional
    public BranchResponse create(UUID hrUserId, BranchRequest request) {
        Company company = writableCompany(hrUserId);
        String provinceName = provinceNameOrThrow(request.getProvinceCode());
        String name = request.getName().strip();
        String nameLower = CompanyBranch.normalizeName(name);
        // Kiểm tra trước để trả 409 rõ ràng; ràng buộc UNIQUE (company_id, name_lower) là lưới an toàn khi hai request đua nhau.
        if (branchRepository.existsByCompanyIdAndNameLower(company.getId(), nameLower)) {
            throw new ConflictException(DUPLICATE_BRANCH_NAME);
        }

        CompanyBranch branch = new CompanyBranch();
        branch.setCompanyId(company.getId());
        branch.setName(name);
        branch.setProvinceCode(request.getProvinceCode());
        branch.setCity(provinceName);
        branch.setAddress(request.getAddress().strip());
        branch.setStatus(BranchStatus.ACTIVE);
        return branchMapper.toResponse(saveOrConflict(branch));
    }

    @Override
    @Transactional
    public BranchResponse update(UUID hrUserId, UUID branchId, BranchRequest request) {
        Company company = writableCompany(hrUserId);
        CompanyBranch branch = ownBranch(company, branchId);
        String provinceName = provinceNameOrThrow(request.getProvinceCode());
        String name = request.getName().strip();
        String nameLower = CompanyBranch.normalizeName(name);
        if (branchRepository.existsByCompanyIdAndNameLowerAndIdNot(company.getId(), nameLower, branch.getId())) {
            throw new ConflictException(DUPLICATE_BRANCH_NAME);
        }

        branch.setName(name);
        branch.setProvinceCode(request.getProvinceCode());
        branch.setCity(provinceName);
        branch.setAddress(request.getAddress().strip());
        return branchMapper.toResponse(saveOrConflict(branch));
    }

    @Override
    @Transactional
    public BranchResponse changeStatus(UUID hrUserId, UUID branchId, BranchStatus status) {
        Company company = writableCompany(hrUserId);
        CompanyBranch branch = ownBranch(company, branchId);
        if (branch.getStatus() == status) {
            return branchMapper.toResponse(branch);
        }
        branch.setStatus(status);
        return branchMapper.toResponse(branchRepository.saveAndFlush(branch));
    }

    /** Mã tỉnh phân biệt hoa thường, không cắt khoảng trắng; mã không có trong danh mục là lỗi theo ô provinceCode. */
    private String provinceNameOrThrow(String code) {
        return provinceService.nameOf(code)
                .orElseThrow(() -> new JobValidationException(Map.of("provinceCode", "Tỉnh/thành không hợp lệ")));
    }

    private Company writableCompany(UUID hrUserId) {
        Company company = companyService.findMine(hrUserId);
        if (company.getStatus() == CompanyStatus.LOCKED) {
            throw new CompanyException(CompanyErrorCode.COMPANY_LOCKED);
        }
        return company;
    }

    /** Chi nhánh của công ty khác và id không tồn tại trả cùng một lỗi 404 để không lộ id có thật. */
    private CompanyBranch ownBranch(Company company, UUID branchId) {
        return branchRepository.findByIdAndCompanyId(branchId, company.getId())
                .orElseThrow(() -> new ResourceNotFoundException(BRANCH_NOT_FOUND));
    }

    private CompanyBranch saveOrConflict(CompanyBranch branch) {
        try {
            return branchRepository.saveAndFlush(branch);
        } catch (DataIntegrityViolationException e) {
            throw new ConflictException(DUPLICATE_BRANCH_NAME);
        }
    }
}
