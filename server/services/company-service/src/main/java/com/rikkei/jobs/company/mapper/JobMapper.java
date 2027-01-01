package com.rikkei.jobs.company.mapper;

import com.rikkei.jobs.company.dto.response.JobResponse;
import com.rikkei.jobs.company.dto.response.JobSkillResponse;
import com.rikkei.jobs.company.dto.response.JobSummary;
import com.rikkei.jobs.company.entity.Job;
import com.rikkei.jobs.company.entity.JobSkill;
import com.rikkei.jobs.company.entity.JobStatus;
import com.rikkei.jobs.company.entity.JobProvince;
import com.rikkei.jobs.company.repository.CompanyBranchRepository;
import com.rikkei.jobs.company.repository.JobProvinceRepository;
import com.rikkei.jobs.company.service.ProvinceService;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class JobMapper {

    /** Bắt buộc trước, rồi điểm tối thiểu giảm dần; cùng điểm thì theo skillId cho thứ tự ổn định. */
    private static final Comparator<JobSkill> SKILL_ORDER = Comparator
            .<JobSkill, Boolean>comparing(JobSkill::isRequired).reversed()
            .thenComparing(Comparator.comparingInt(JobSkill::getMinScore).reversed())
            .thenComparing(JobSkill::getSkillId);

    private final CompanyBranchRepository branchRepository;
    private final JobProvinceRepository jobProvinceRepository;
    private final ProvinceService provinceService;

    public JobResponse toResponse(Job job, List<JobSkill> skills) {
        List<JobSkillResponse> sorted = skills.stream()
                .sorted(SKILL_ORDER)
                .map(s -> new JobSkillResponse(s.getSkillId(), s.isRequired(), s.getMinScore()))
                .toList();
        List<com.rikkei.jobs.company.dto.response.ProvinceResponse> provinces = provinceService.resolve(
                jobProvinceRepository.findByJobId(job.getId()).stream().map(JobProvince::getProvinceCode).toList());
        UUID branchId = job.getBranchId();
        // Một truy vấn lấy tên chi nhánh cho mỗi JD: chỉ dùng cho chi tiết/tạo/sửa (một JD). Danh sách dùng toSummary
        // (không có branchName); nếu sau này danh sách cần branchName thì nạp tên theo lô để tránh N+1.
        String branchName = branchId == null ? null : branchRepository.findNameById(branchId).orElse(null);
        List<String> images = job.getImages() == null
                ? List.of()
                : job.getImages().stream().filter(Objects::nonNull).toList();
        return new JobResponse(job.getId(), job.getCompanyId(), job.getTitle(), job.getPosition(), job.getLevel(),
                job.getType(), job.getQuantity(), job.getCity(), job.getAddress(), provinces, branchId, branchName,
                job.getWorkMode(), job.getSalaryMin(), job.getSalaryMax(), job.getDescription(),
                job.getRequirements(), job.getBenefits(), job.getDeadline(), job.getStatus(),
                job.getStatus() == JobStatus.REJECTED ? job.getRejectReason() : null,
                job.getReviewedAt(), job.getCreatedAt(), job.getUpdatedAt(), sorted, job.getPreferredBatch(),
                job.getDurationWeeks(), images);
    }

    public JobSummary toSummary(Job job, int requiredSkillCount) {
        return new JobSummary(job.getId(), job.getTitle(), job.getLevel(), job.getStatus(), job.getDeadline(),
                job.getUpdatedAt(), requiredSkillCount,
                job.getStatus() == JobStatus.REJECTED ? job.getRejectReason() : null);
    }
}
