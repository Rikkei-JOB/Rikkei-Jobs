package com.rikkei.jobs.company.service.impl;

import com.rikkei.jobs.company.dto.response.InterviewBranchItem;
import com.rikkei.jobs.company.dto.response.InterviewBranchesResponse;
import com.rikkei.jobs.company.dto.response.JobOfferBranchesResponse;
import com.rikkei.jobs.company.dto.response.JobOfferLocationResponse;
import com.rikkei.jobs.company.entity.CompanyBranch;
import com.rikkei.jobs.company.entity.JobProvince;
import com.rikkei.jobs.company.service.ProvinceService;
import com.rikkei.jobs.company.repository.CompanyBranchRepository;
import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.company.client.IdentityClient;
import com.rikkei.jobs.company.client.IdentityUserStatus;
import com.rikkei.jobs.company.dto.response.JobApplicationContextResponse;
import com.rikkei.jobs.company.dto.response.JobSkillsResponse;
import com.rikkei.jobs.company.entity.BranchStatus;
import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyHr;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.entity.Job;
import com.rikkei.jobs.company.entity.JobStatus;
import com.rikkei.jobs.company.repository.CompanyHrRepository;
import com.rikkei.jobs.company.repository.CompanyRepository;
import com.rikkei.jobs.company.repository.JobProvinceRepository;
import com.rikkei.jobs.company.repository.JobRepository;
import com.rikkei.jobs.company.repository.JobSkillRepository;
import com.rikkei.jobs.company.service.JobContextService;
import com.rikkei.jobs.company.util.JobRules;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class JobContextServiceImpl implements JobContextService {

    private static final String NOT_FOUND = "Không tìm thấy JD";
    /** identity chỉ nhận tối đa 100 id mỗi lần lookup (cùng quy ước StaffCompanyServiceImpl). */
    private static final int LOOKUP_BATCH_SIZE = 100;

    private final JobRepository jobs;
    private final JobSkillRepository jobSkills;
    private final CompanyRepository companies;
    private final CompanyHrRepository companyHrs;
    private final IdentityClient identity;
    private final CompanyBranchRepository branches;
    private final JobProvinceRepository jobProvinces;
    private final ProvinceService provinceService;

    @Override
    @Transactional(readOnly = true)
    public JobOfferLocationResponse offerLocation(UUID jobId, UUID companyId) {
        var job = requireCompanyJob(jobId, companyId);
        if (job.getBranchId() == null) {
            // Không gắn chi nhánh trực tiếp: chỉ suy ra khi JD có đúng một tỉnh và công ty có đúng một
            // chi nhánh ACTIVE ở tỉnh đó. Suy ra chỉ để đọc, không ghi gì vào DB.
            var provinces = jobProvinces.findByJobId(jobId);
            if (provinces.size() == 1) {
                var candidates = branches.findByCompanyIdAndStatusAndProvinceCode(
                    companyId, BranchStatus.ACTIVE, provinces.get(0).getProvinceCode());
                if (candidates.size() == 1) {
                    var inferred = candidates.get(0);
                    return new JobOfferLocationResponse(jobId, companyId, inferred.getId(),
                        inferred.getName(), inferred.getAddress(), inferred.getCity(), BranchStatus.ACTIVE.name());
                }
            }
            return new JobOfferLocationResponse(jobId, companyId, null, null, null, null, null);
        }
        var branch = branches.findByIdAndCompanyId(job.getBranchId(), companyId)
            .orElseThrow(() -> new ResourceNotFoundException(NOT_FOUND));
        return new JobOfferLocationResponse(jobId, companyId, branch.getId(),
            branch.getName(), branch.getAddress(), branch.getCity(), branch.getStatus().name());
    }

    @Override
    @Transactional(readOnly = true)
    public JobOfferBranchesResponse offerBranches(UUID jobId, UUID companyId) {
        Job job = requireCompanyJob(jobId, companyId);
        var options = branchesInJobProvinces(jobId, companyId).branches();
        UUID attached = job.getBranchId();
        UUID defaultBranchId = options.stream().anyMatch(branch -> branch.id().equals(attached)) ? attached : null;
        return new JobOfferBranchesResponse(jobId, companyId, defaultBranchId, options);
    }

    @Override
    @Transactional(readOnly = true)
    public InterviewBranchesResponse interviewBranches(UUID jobId, UUID companyId) {
        requireCompanyJob(jobId, companyId);
        return branchesInJobProvinces(jobId, companyId);
    }

    private Job requireCompanyJob(UUID jobId, UUID companyId) {
        return jobs.findByIdAndCompanyId(jobId, companyId)
            .orElseThrow(() -> new ResourceNotFoundException(NOT_FOUND));
    }

    private InterviewBranchesResponse branchesInJobProvinces(UUID jobId, UUID companyId) {
        // Chỉ dựa trên tỉnh của JD (không dùng Job.branchId); tỉnh theo thứ tự danh mục.
        var provinces = provinceService.resolve(
            jobProvinces.findByJobId(jobId).stream().map(JobProvince::getProvinceCode).toList());
        if (provinces.isEmpty()) {
            return new InterviewBranchesResponse(jobId, companyId, List.of(), List.of());
        }
        Map<String, Integer> order = new HashMap<>();
        for (int i = 0; i < provinces.size(); i++) {
            order.put(provinces.get(i).code(), i);
        }
        var items = branches.findByCompanyIdAndStatusAndProvinceCodeIn(companyId, BranchStatus.ACTIVE, order.keySet())
            .stream()
            .sorted(Comparator.<CompanyBranch>comparingInt(b -> order.get(b.getProvinceCode()))
                .thenComparing(CompanyBranch::getNameLower))
            .map(b -> new InterviewBranchItem(b.getId(), b.getName(), b.getAddress(), b.getProvinceCode(), b.getCity()))
            .toList();
        return new InterviewBranchesResponse(jobId, companyId, provinces, items);
    }

    /**
     * Cố ý không dùng @Transactional: activeHrEmails gọi HTTP sang identity, nếu nằm trong transaction thì giữ
     * connection DB suốt lúc chờ mạng. Mỗi lời gọi repository tự mở và trả connection (open-in-view tắt).
     */
    @Override
    public JobApplicationContextResponse applicationContext(UUID jobId) {
        Job job = jobs.findById(jobId).orElseThrow(() -> new ResourceNotFoundException(NOT_FOUND));
        Company company = companies.findById(job.getCompanyId())
                .orElseThrow(() -> new ResourceNotFoundException(NOT_FOUND));
        // JD chưa có hạn (chỉ DRAFT) trả createdAt để không bao giờ "còn hạn".
        OffsetDateTime deadline = job.getDeadline() != null
                ? JobRules.applicationDeadline(job.getDeadline())
                : job.getCreatedAt().atZone(JobRules.ZONE).toOffsetDateTime();
        return new JobApplicationContextResponse(job.getId(), company.getId(), job.getTitle(), company.getName(),
                job.getStatus().name(), deadline, company.getStatus() == CompanyStatus.LOCKED,
                activeHrEmails(company.getId()));
    }

    @Override
    @Transactional(readOnly = true)
    public JobSkillsResponse skillRequirements(UUID jobId) {
        Job job = jobs.findById(jobId).orElseThrow(() -> new ResourceNotFoundException(NOT_FOUND));
        if (job.getStatus() != JobStatus.APPROVED && job.getStatus() != JobStatus.CLOSED) {
            throw new ResourceNotFoundException(NOT_FOUND);
        }
        List<JobSkillsResponse.SkillRequirement> skills = jobSkills.findByJobId(job.getId()).stream()
                .map(s -> new JobSkillsResponse.SkillRequirement(s.getSkillId(), s.isRequired(), s.getMinScore()))
                .toList();
        return new JobSkillsResponse(job.getId(), job.getTitle(), job.getStatus().name(), skills);
    }

    private List<String> activeHrEmails(UUID companyId) {
        List<UUID> hrIds = companyHrs.findByCompanyId(companyId).stream()
                .filter(hr -> hr.getLockedAt() == null)
                .map(CompanyHr::getUserId)
                .toList();
        if (hrIds.isEmpty()) {
            return List.of();
        }
        List<IdentityUserStatus> found = new ArrayList<>();
        for (int from = 0; from < hrIds.size(); from += LOOKUP_BATCH_SIZE) {
            found.addAll(identity.lookupUsers(hrIds.subList(from, Math.min(from + LOOKUP_BATCH_SIZE, hrIds.size()))));
        }
        return found.stream()
                .filter(u -> "ACTIVE".equals(u.status()))
                .map(IdentityUserStatus::email)
                .filter(e -> e != null && !e.isBlank())
                .map(e -> e.toLowerCase(Locale.ROOT))
                .distinct()
                .toList();
    }
}
