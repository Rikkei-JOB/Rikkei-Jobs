package com.rikkei.jobs.company.service.impl;

import com.rikkei.jobs.common.pagination.PageBounds;

import static com.rikkei.jobs.company.mapper.CompanyMapper.blankToNull;

import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.common.dto.response.PageResponse;
import com.rikkei.jobs.common.util.HtmlSanitizer;
import com.rikkei.jobs.company.client.SkillCatalogClient;
import com.rikkei.jobs.company.config.AppProperties;
import com.rikkei.jobs.company.config.exception.CompanyErrorCode;
import com.rikkei.jobs.company.config.exception.CompanyException;
import com.rikkei.jobs.company.config.exception.JobValidationException;
import com.rikkei.jobs.company.dto.request.JobRequest;
import com.rikkei.jobs.company.dto.request.JobSkillRequest;
import com.rikkei.jobs.company.dto.response.JobResponse;
import com.rikkei.jobs.company.dto.response.JobStatusSummary;
import com.rikkei.jobs.company.dto.response.JobSummary;
import com.rikkei.jobs.company.dto.response.ProvinceResponse;
import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.entity.Job;
import com.rikkei.jobs.company.entity.JobProvince;
import com.rikkei.jobs.company.entity.JobSkill;
import com.rikkei.jobs.company.entity.JobStatus;
import com.rikkei.jobs.company.mapper.JobMapper;
import com.rikkei.jobs.company.repository.CompanyBranchRepository;
import com.rikkei.jobs.company.repository.JobProvinceRepository;
import com.rikkei.jobs.company.repository.JobRepository;
import com.rikkei.jobs.company.repository.JobSkillRepository;
import com.rikkei.jobs.company.repository.MatchScoreRepository;
import com.rikkei.jobs.company.service.CompanyService;
import com.rikkei.jobs.company.service.JobService;
import com.rikkei.jobs.company.service.ProvinceService;
import com.rikkei.jobs.company.util.CloudinaryImages;
import com.rikkei.jobs.company.util.JobRules;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Thứ tự kiểm tra khi ghi: công ty (LOCKED) → JD của công ty (404) → trạng thái → dữ liệu → danh mục kỹ năng
 * (chỉ khi có skills) → ghi. Danh mục được gọi trước mọi lệnh ghi nên profile-service lỗi không để lại lưu dở dang.
 * Xung đột @Version (ObjectOptimisticLockingFailureException) được CompanyExceptionHandler đổi thành 409 CONFLICT.
 */
@Service
@RequiredArgsConstructor
public class JobServiceImpl implements JobService {

    private static final int MAX_SKILLS = 20;
    private static final String SKILLS = "skills";

    private final CompanyService companyService;
    private final CompanyBranchRepository branchRepository;
    private final JobRepository jobRepository;
    private final JobSkillRepository jobSkillRepository;
    private final JobProvinceRepository jobProvinceRepository;
    private final ProvinceService provinceService;
    private final MatchScoreRepository matchScoreRepository;
    private final SkillCatalogClient skillCatalog;
    private final JobMapper jobMapper;
    private final Clock clock;
    private final AppProperties appProperties;

    @Override
    @Transactional
    public JobResponse create(UUID hrUserId, JobRequest req, String authorization) {
        Company company = writableCompany(hrUserId);
        validateSave(req, List.of(), authorization);
        List<ProvinceResponse> provinces = provinceService.resolve(req.getProvinceCodes());

        Job job = new Job();
        job.setCompanyId(company.getId());
        job.setCreatedBy(hrUserId);
        job.setStatus(JobStatus.DRAFT);
        applyGeneral(job, req);
        job.setImages(req.getImages() == null ? new ArrayList<>() : new ArrayList<>(req.getImages()));
        job.setCity(cityOf(provinces));
        Job saved = jobRepository.saveAndFlush(job);
        jobProvinceRepository.saveAll(toProvinceEntities(saved.getId(), codesOf(provinces)));

        List<JobSkill> skills = req.getSkills() == null
                ? List.of()
                : jobSkillRepository.saveAll(toEntities(saved.getId(), req.getSkills()));
        return jobMapper.toResponse(saved, skills);
    }

    @Override
    @Transactional
    public JobResponse update(UUID hrUserId, UUID jobId, JobRequest req, String authorization) {
        Company company = writableCompany(hrUserId);
        Job job = editableJob(company, jobId);
        validateSave(req, job.getImages(), authorization);
        applyGeneral(job, req);
        // images null = client không gửi ảnh → giữ nguyên; mảng (kể cả rỗng) thì thay.
        if (req.getImages() != null) {
            job.setImages(new ArrayList<>(req.getImages()));
        }
        // provinceCodes null = client không gửi tỉnh (ví dụ chỉ sửa tiêu đề) → giữ nguyên tỉnh, city và branch cũ.
        // Chỉ thay khi client gửi mảng (kể cả mảng rỗng = xoá hết tỉnh).
        List<String> codes = null;
        if (req.getProvinceCodes() != null) {
            List<ProvinceResponse> provinces = provinceService.resolve(req.getProvinceCodes());
            codes = codesOf(provinces);
            job.setCity(cityOf(provinces));
            detachBranchOutside(job, codes);
        }
        return finishEdit(job, req.getSkills(), codes);
    }

    @Override
    @Transactional
    public JobResponse replaceSkills(UUID hrUserId, UUID jobId, List<JobSkillRequest> skills, String authorization) {
        Company company = writableCompany(hrUserId);
        Job job = editableJob(company, jobId);
        String error = skillsError(skills);
        if (error != null) {
            throw new JobValidationException(Map.of(SKILLS, error));
        }
        checkCatalog(skills, authorization);
        return finishEdit(job, skills, null);
    }

    @Override
    @Transactional
    public JobResponse submit(UUID hrUserId, UUID jobId) {
        Job job = ownJob(writableCompany(hrUserId), jobId);
        if (job.getStatus() != JobStatus.DRAFT && job.getStatus() != JobStatus.REJECTED) {
            throw new CompanyException(CompanyErrorCode.INVALID_JOB_STATUS);
        }
        List<JobSkill> skills = jobSkillRepository.findByJobId(job.getId());
        Map<String, String> errors = JobRules.submitErrors(job, skills, savedProvinceCodes(job.getId()),
                JobRules.today(clock));
        if (!errors.isEmpty()) {
            throw new JobValidationException(errors);
        }
        job.setStatus(JobStatus.PENDING);
        job.setRejectReason(null);
        return jobMapper.toResponse(jobRepository.saveAndFlush(job), skills);
    }

    @Override
    @Transactional
    public JobResponse close(UUID hrUserId, UUID jobId) {
        Job job = ownJob(writableCompany(hrUserId), jobId);
        if (job.getStatus() != JobStatus.APPROVED) {
            throw new CompanyException(CompanyErrorCode.INVALID_JOB_STATUS);
        }
        job.setStatus(JobStatus.CLOSED);
        return jobMapper.toResponse(jobRepository.saveAndFlush(job), jobSkillRepository.findByJobId(job.getId()));
    }

    @Override
    @Transactional(readOnly = true)
    public JobResponse get(UUID hrUserId, UUID jobId) {
        Company company = companyService.findMine(hrUserId);
        Job job = ownJob(company, jobId);
        return jobMapper.toResponse(job, jobSkillRepository.findByJobId(job.getId()));
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<JobSummary> listMine(UUID hrUserId, JobStatus status, int page, int size) {
        return listMine(hrUserId, status, page, size, null);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<JobSummary> listMine(UUID hrUserId, JobStatus status, int page, int size, String q) {
        if (q != null && q.length() > 200) throw new BadRequestException("Từ khóa tối đa 200 ký tự.");
        String query = normalizeSearch(q);
        if (page < 1 || size < 1 || size > 100) {
            throw new BadRequestException("Phân trang không hợp lệ.");
        }
        Company company = companyService.findMine(hrUserId);
        PageRequest pageable = PageRequest.of(PageBounds.index(page, size), size,
                Sort.by(Sort.Order.desc("updatedAt"), Sort.Order.desc("id")));
        Page<Job> result;
        if (query.isEmpty()) {
            result = status == null ? jobRepository.findByCompanyId(company.getId(), pageable)
                : jobRepository.findByCompanyIdAndStatus(company.getId(), status, pageable);
        } else {
            // Names are normalized in Java so PostgreSQL and H2 use the same accent-insensitive rules.
            var matches = jobRepository.findByCompanyId(company.getId(),
                org.springframework.data.domain.Pageable.unpaged(pageable.getSort())).getContent().stream()
                .filter(job -> status == null || job.getStatus() == status)
                .filter(job -> normalizeSearch(job.getTitle()).contains(query)).toList();
            int from = (int) Math.min(pageable.getOffset(), matches.size());
            result = new org.springframework.data.domain.PageImpl<>(
                matches.subList(from, Math.min(from + size, matches.size())), pageable, matches.size());
        }
        List<UUID> ids = result.getContent().stream().map(Job::getId).toList();
        Map<UUID, Integer> requiredCounts = new HashMap<>();
        if (!ids.isEmpty()) {
            for (Object[] row : jobSkillRepository.countRequiredByJobIds(ids)) {
                requiredCounts.put((UUID) row[0], ((Number) row[1]).intValue());
            }
        }
        return PageResponse.of(result, result.getContent().stream()
                .map(j -> jobMapper.toSummary(j, requiredCounts.getOrDefault(j.getId(), 0))).toList());
    }

    @Override
    @Transactional(readOnly = true)
    public JobStatusSummary summaryMine(UUID hrUserId) {
        Company company = companyService.findMine(hrUserId);
        Map<JobStatus, Long> byStatus = new EnumMap<>(JobStatus.class);
        for (JobStatus s : JobStatus.values()) {
            byStatus.put(s, 0L);
        }
        long total = 0;
        for (Object[] row : jobRepository.countByStatus(company.getId())) {
            long count = ((Number) row[1]).longValue();
            byStatus.put((JobStatus) row[0], count);
            total += count;
        }
        LocalDate today = JobRules.today(clock);
        long expiringSoon = jobRepository.countByCompanyIdAndStatusAndDeadlineBetween(
                company.getId(), JobStatus.APPROVED, today, today.plusDays(7));
        return new JobStatusSummary(total, byStatus, expiringSoon);
    }

    // ---- các bước dùng chung ----

    private Company writableCompany(UUID hrUserId) {
        Company company = companyService.findMine(hrUserId);
        if (company.getStatus() == CompanyStatus.LOCKED) {
            throw new CompanyException(CompanyErrorCode.COMPANY_LOCKED);
        }
        return company;
    }

    /** JD của công ty khác và id không tồn tại cho cùng một lỗi 404. */
    private Job ownJob(Company company, UUID jobId) {
        return jobRepository.findByIdAndCompanyId(jobId, company.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy JD"));
    }

    private Job editableJob(Company company, UUID jobId) {
        Job job = ownJob(company, jobId);
        if (job.getStatus() == JobStatus.PENDING || job.getStatus() == JobStatus.CLOSED) {
            throw new CompanyException(CompanyErrorCode.JOB_NOT_EDITABLE);
        }
        return job;
    }

    /** Kiểm tra mức "mọi lần lưu", rồi danh mục kỹ năng nếu request có skills. */
    private void validateSave(JobRequest req, List<String> existingImages, String authorization) {
        if (req.getProvinceCodes() != null
                && req.getProvinceCodes().stream().anyMatch(code -> !provinceService.exists(code))) {
            throw new JobValidationException(Map.of("provinceCodes", "Tỉnh/thành không hợp lệ"));
        }
        if (req.getType() != com.rikkei.jobs.company.entity.JobType.INTERNSHIP
                && (req.getPreferredBatch() != null || req.getDurationWeeks() != null)) {
            throw new JobValidationException(Map.of("type", "Thông tin thực tập chỉ áp dụng cho JD INTERNSHIP"));
        }
        if (req.getPreferredBatch() != null && req.getPreferredBatch().isBlank()) {
            throw new JobValidationException(Map.of("preferredBatch", "Mã đợt không được để trống"));
        }
        Map<String, String> errors = new LinkedHashMap<>(JobRules.saveErrors(req, JobRules.today(clock)));
        CloudinaryImages.firstError(req.getImages(), appProperties.getCloudinary().getCloudName(), existingImages)
                .ifPresent(msg -> errors.put("images", msg));
        if (req.getSkills() != null && !errors.containsKey(SKILLS)) {
            String error = skillsError(req.getSkills());
            if (error != null) {
                errors.put(SKILLS, error);
            }
        }
        if (!errors.isEmpty()) {
            throw new JobValidationException(errors);
        }
        if (req.getSkills() != null) {
            checkCatalog(req.getSkills(), authorization);
        }
    }

    /**
     * Quy tắc cấu trúc của danh sách kỹ năng, kiểm ở service vì PUT /jobs/{id}/skills nhận mảng trần
     * (ràng buộc Bean Validation trên tham số List không đổi được thành 400 VALIDATION_ERROR).
     * Với JobRequest, Bean Validation đã chặn phần lớn; ở đây còn chặn phần tử null.
     */
    private static String skillsError(List<JobSkillRequest> skills) {
        if (skills == null) {
            return "Danh sách kỹ năng không được để trống";
        }
        if (skills.size() > MAX_SKILLS) {
            return "Tối đa 20 kỹ năng";
        }
        Set<UUID> seen = new HashSet<>();
        for (JobSkillRequest s : skills) {
            if (s == null || s.getSkillId() == null) {
                return "Mã kỹ năng không được để trống";
            }
            if (s.getRequired() == null) {
                return "Cần chọn kỹ năng bắt buộc hay không";
            }
            if (s.getMinScore() == null || s.getMinScore() < 1 || s.getMinScore() > 100) {
                return "Điểm tối thiểu từ 1 đến 100";
            }
            if (!seen.add(s.getSkillId())) {
                return "Kỹ năng bị trùng";
            }
        }
        return null;
    }

    /** Gọi profile-service (lỗi → 503 EXTERNAL_UNAVAILABLE); id ngoài danh mục → 400 errors.skills. */
    private void checkCatalog(List<JobSkillRequest> skills, String authorization) {
        Set<UUID> catalog = skillCatalog.skillIds(authorization);
        boolean unknown = skills.stream().anyMatch(s -> !catalog.contains(s.getSkillId()));
        if (unknown) {
            throw new JobValidationException(Map.of(SKILLS, "Kỹ năng không có trong danh mục"));
        }
    }

    /**
     * Thay toàn bộ thông tin chung (field không gửi bị xoá), trừ title luôn bắt buộc. city do tỉnh quyết định,
     * address và branch_id không do request quyết định nên không đụng tới ở đây.
     */
    private static void applyGeneral(Job job, JobRequest req) {
        job.setTitle(req.getTitle().strip());
        job.setPosition(blankToNull(req.getPosition()));
        job.setLevel(req.getLevel());
        job.setType(req.getType());
        job.setPreferredBatch(blankToNull(req.getPreferredBatch()));
        job.setDurationWeeks(req.getDurationWeeks());
        job.setQuantity(req.getQuantity());
        job.setWorkMode(req.getWorkMode());
        job.setSalaryMin(req.getSalaryMin());
        job.setSalaryMax(req.getSalaryMax());
        job.setDescription(sanitizeRichText(req.getDescription()));
        job.setRequirements(sanitizeRichText(req.getRequirements()));
        job.setBenefits(sanitizeRichText(req.getBenefits()));
        job.setDeadline(req.getDeadline());
    }

    /** Lọc HTML cho trường rich text; nếu sau khi lọc văn bản thuần rỗng (chỉ thẻ trống hoặc &nbsp;) thì lưu null. */
    private static String sanitizeRichText(String value) {
        String sanitized = blankToNull(HtmlSanitizer.sanitize(value));
        if (sanitized == null || JobRules.isRichTextBlank(sanitized)) {
            return null;
        }
        return sanitized;
    }

    /** Tên các tỉnh theo thứ tự danh mục nối bằng ", "; không có tỉnh thì null (cột jobs.city nới 600 ký tự). */
    private static String cityOf(List<ProvinceResponse> provinces) {
        return provinces.isEmpty() ? null
                : provinces.stream().map(ProvinceResponse::name).collect(java.util.stream.Collectors.joining(", "));
    }

    private static List<String> codesOf(List<ProvinceResponse> provinces) {
        return provinces.stream().map(ProvinceResponse::code).toList();
    }

    private static List<JobProvince> toProvinceEntities(UUID jobId, Collection<String> codes) {
        return new LinkedHashSet<>(codes).stream().map(code -> new JobProvince(jobId, code)).toList();
    }

    private List<String> savedProvinceCodes(UUID jobId) {
        return jobProvinceRepository.findByJobId(jobId).stream().map(JobProvince::getProvinceCode).toList();
    }

    /**
     * Gỡ chi nhánh cũ của JD khi chi nhánh có tỉnh mà tỉnh đó không còn trong tập tỉnh mới. Chi nhánh chưa rõ tỉnh
     * (province_code null) thì giữ nguyên. branch_id không còn do request quyết định.
     */
    private void detachBranchOutside(Job job, Collection<String> codes) {
        if (job.getBranchId() == null) {
            return;
        }
        branchRepository.findById(job.getBranchId()).ifPresent(branch -> {
            if (branch.getProvinceCode() != null && !codes.contains(branch.getProvinceCode())) {
                job.setBranchId(null);
            }
        });
    }

    /**
     * Phần chung của PUT /jobs/{id} và PUT /jobs/{id}/skills sau khi đã áp thông tin mới lên entity.
     * {@code newSkills} null = giữ kỹ năng cũ; {@code newProvinceCodes} null = giữ tỉnh cũ. JD APPROVED phải qua kiểm tra gửi duyệt trên dữ liệu sau khi sửa
     * (lỗi → ném, transaction rollback, JD vẫn APPROVED) rồi chuyển PENDING, giữ reviewed_by/at cũ.
     */
    private JobResponse finishEdit(Job job, List<JobSkillRequest> newSkills, List<String> newProvinceCodes) {
        // Không nạp kỹ năng cũ khi sắp thay: bulk delete không đồng bộ persistence context, nên context
        // không được giữ JobSkill cũ trùng khoá với bản ghi sắp chèn.
        List<JobSkill> skills = newSkills == null
                ? jobSkillRepository.findByJobId(job.getId())
                : toEntities(job.getId(), newSkills);

        if (job.getStatus() == JobStatus.APPROVED) {
            Collection<String> provinceCodes = newProvinceCodes != null ? newProvinceCodes
                    : savedProvinceCodes(job.getId());
            Map<String, String> errors = JobRules.submitErrors(job, skills, provinceCodes, JobRules.today(clock));
            if (!errors.isEmpty()) {
                throw new JobValidationException(errors);
            }
            job.setStatus(JobStatus.PENDING);
        }

        if (newSkills != null) {
            // Chỉ đổi kỹ năng thì jobs không có cột nào đổi: gán updatedAt để có UPDATE và @Version tăng.
            job.setUpdatedAt(Instant.now(clock));
            // deleteByJobId flush thay đổi đang chờ trước khi chạy, và lệnh xoá hàng loạt chạy ngay xuống DB,
            // nên các bản ghi chèn sau không đụng khoá cũ.
            jobSkillRepository.deleteByJobId(job.getId());
            skills = jobSkillRepository.saveAll(skills);
            matchScoreRepository.markStaleByJobId(job.getId());
        }
        if (newProvinceCodes != null) {
            // Thay toàn bộ tỉnh: xoá hàng loạt rồi chèn lại. Không nạp JobProvince cũ của JD này trước đó
            // (xem javadoc deleteByJobId) để context không giữ bản ghi trùng khoá với bản ghi sắp chèn.
            jobProvinceRepository.deleteByJobId(job.getId());
            jobProvinceRepository.saveAll(toProvinceEntities(job.getId(), newProvinceCodes));
        }
        Job saved = jobRepository.saveAndFlush(job);
        return jobMapper.toResponse(saved, skills);
    }

    private static List<JobSkill> toEntities(UUID jobId, List<JobSkillRequest> skills) {
        return skills.stream()
                .map(s -> new JobSkill(jobId, s.getSkillId(), s.getRequired(), s.getMinScore()))
                .toList();
    }
    private static String normalizeSearch(String value) {
        return value == null ? "" : java.text.Normalizer.normalize(value.trim().toLowerCase(java.util.Locale.ROOT)
            .replace('đ', 'd'), java.text.Normalizer.Form.NFD).replaceAll("\\p{M}+", "").replaceAll("\\s+", " ");
    }
}
