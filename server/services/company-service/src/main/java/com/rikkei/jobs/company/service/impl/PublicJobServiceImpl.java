package com.rikkei.jobs.company.service.impl;

import static com.rikkei.jobs.company.repository.PublicJobSpecifications.anySkill;
import static com.rikkei.jobs.company.repository.PublicJobSpecifications.cityContains;
import static com.rikkei.jobs.company.repository.PublicJobSpecifications.equal;
import static com.rikkei.jobs.company.repository.PublicJobSpecifications.inProvince;
import static com.rikkei.jobs.company.repository.PublicJobSpecifications.keyword;
import static com.rikkei.jobs.company.repository.PublicJobSpecifications.ordered;
import static com.rikkei.jobs.company.repository.PublicJobSpecifications.positionContains;
import static com.rikkei.jobs.company.repository.PublicJobSpecifications.salaryOverlaps;
import static com.rikkei.jobs.company.repository.PublicJobSpecifications.visible;

import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.common.dto.response.PageResponse;
import com.rikkei.jobs.company.config.AppProperties;
import com.rikkei.jobs.company.config.exception.CompanyException;
import com.rikkei.jobs.company.dto.response.JobSkillResponse;
import com.rikkei.jobs.company.dto.response.PublicCompanyDetail;
import com.rikkei.jobs.company.dto.response.PublicCompanyItem;
import com.rikkei.jobs.company.dto.response.PublicCompanySummary;
import com.rikkei.jobs.company.dto.response.PublicJobDetail;
import com.rikkei.jobs.company.dto.response.PublicJobItem;
import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.entity.Job;
import com.rikkei.jobs.company.entity.JobSkill;
import com.rikkei.jobs.company.entity.JobStatus;
import com.rikkei.jobs.company.repository.CompanyRepository;
import com.rikkei.jobs.company.repository.JobRepository;
import com.rikkei.jobs.company.repository.JobSkillRepository;
import com.rikkei.jobs.company.service.PublicJobService;
import com.rikkei.jobs.company.util.JobRules;
import java.time.Clock;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class PublicJobServiceImpl implements PublicJobService {

    private static final String JOB_NOT_FOUND = "Không tìm thấy tin tuyển dụng hoặc tin đã hết hạn.";
    private static final String COMPANY_NOT_FOUND = "Không tìm thấy công ty.";
    /** Cùng thứ tự với JobMapper: kỹ năng bắt buộc trước, rồi điểm tối thiểu giảm dần. */
    private static final Comparator<JobSkill> SKILL_ORDER = Comparator
            .comparing((JobSkill s) -> !s.isRequired())
            .thenComparing(JobSkill::getMinScore, Comparator.reverseOrder())
            .thenComparing(JobSkill::getSkillId);

    private final JobRepository jobRepository;
    private final JobSkillRepository jobSkillRepository;
    private final CompanyRepository companyRepository;
    private final JobListMatcher matcher;
    private final JobViewRecorder viewRecorder;
    private final AppProperties appProperties;
    private final Clock clock;

    /** Cố ý không dùng @Transactional ở search: lời gọi HTTP sang profile-service không được nằm trong transaction DB. */
    @Override
    public PageResponse<PublicJobItem> search(JobQuery q, AuthPrincipal viewer, String authorization) {
        if (q.page() < 1 || q.size() < 1 || q.size() > 100) {
            throw new BadRequestException("Phân trang không hợp lệ.");
        }
        String sort = q.sort();
        if (sort != null && !sort.equals("newest") && !sort.equals("salary") && !sort.equals("match")) {
            throw new BadRequestException("Kiểu sắp xếp không hợp lệ.");
        }
        // Mọi điều kiện lọc/hiển thị dựng một lần, dùng chung cho cả ba kiểu sắp để luật hiển thị không lệch nhau.
        Specification<Job> filters = Specification.where(visible(JobRules.today(clock)))
                .and(keyword(likePattern(q.q()), ids(q.qSkillIds())))
                .and(positionContains(likePattern(q.position())))
                .and(anySkill(ids(q.skillIds())))
                .and(cityContains(likePattern(q.city())))
                .and(inProvince(q.provinceCode()))
                .and(equal("level", q.level()))
                .and(equal("workMode", q.workMode()))
                .and(equal("type", q.type()))
                .and(equal("companyId", q.companyId()))
                .and(salaryOverlaps(q.salaryFrom(), q.salaryTo()));

        // sort=match chỉ có nghĩa với ứng viên; các vai trò khác coi như newest.
        if ("match".equals(sort) && isCandidate(viewer)) {
            return searchByMatch(q, viewer, authorization, filters);
        }

        Page<Job> page = jobRepository.findAll(
                filters.and(ordered("salary".equals(sort))), PageRequest.of(q.page() - 1, q.size()));

        List<Job> content = page.getContent();
        Map<UUID, Integer> scores;
        if (isCandidate(viewer) && !content.isEmpty()) {
            List<UUID> jobIds = content.stream().map(Job::getId).toList();
            try {
                scores = matcher.scores(jobIds, viewer.getUserId(), authorization);
            } catch (CompanyException e) {
                log.warn("Không tính được điểm khớp cho danh sách việc làm: {}", e.getMessage());
                scores = Map.of();
            }
        } else {
            scores = Map.of();
        }

        return PageResponse.of(page, items(content, scores));
    }

    /**
     * sort=match: lấy tối đa matchSortLimit JD mới nhất thoả bộ lọc, chấm điểm một lần rồi xếp và cắt trang
     * trong bộ nhớ. Lỗi profile-service không bị nuốt (503), vì thứ tự trả về phụ thuộc vào điểm.
     */
    private PageResponse<PublicJobItem> searchByMatch(
            JobQuery q, AuthPrincipal viewer, String authorization, Specification<Job> filters) {
        int limit = Math.max(1, appProperties.getJobBoard().getMatchSortLimit());
        List<Job> jobs = jobRepository.findAll(filters.and(ordered(false)), PageRequest.of(0, limit)).getContent();
        if (jobs.isEmpty()) {
            return new PageResponse<>(List.of(), 0, q.page(), q.size());
        }
        Map<UUID, Integer> scores = matcher.scores(
                jobs.stream().map(Job::getId).toList(), viewer.getUserId(), authorization);

        // Điểm giảm dần, rồi mới nhất trước, rồi id giảm dần để thứ tự ổn định giữa các lần gọi.
        List<Job> ranked = jobs.stream()
                .sorted(Comparator
                        .comparingInt((Job j) -> scores.getOrDefault(j.getId(), 0)).reversed()
                        .thenComparing(Job::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(Job::getId, Comparator.reverseOrder()))
                .toList();

        // (page - 1) * size có thể tràn int khi page rất lớn; tính bằng long rồi mới ép về kích thước tập.
        int from = (int) Math.min((long) (q.page() - 1) * q.size(), ranked.size());
        int to = (int) Math.min((long) from + q.size(), ranked.size());
        return new PageResponse<>(items(ranked.subList(from, to), scores), ranked.size(), q.page(), q.size());
    }

    private static boolean isCandidate(AuthPrincipal viewer) {
        return viewer != null && viewer.getRole() == Role.CANDIDATE;
    }

    private List<PublicJobItem> items(List<Job> jobs, Map<UUID, Integer> scores) {
        if (jobs.isEmpty()) {
            return List.of();
        }
        List<UUID> jobIds = jobs.stream().map(Job::getId).toList();
        Map<UUID, List<JobSkillResponse>> skills = jobSkillRepository.findByJobIdIn(jobIds).stream()
                .sorted(SKILL_ORDER)
                .collect(Collectors.groupingBy(
                        JobSkill::getJobId, Collectors.mapping(PublicJobServiceImpl::skill, Collectors.toList())));
        Map<UUID, Company> companies = companyRepository.findAllById(
                        jobs.stream().map(Job::getCompanyId).distinct().toList())
                .stream().collect(Collectors.toMap(Company::getId, Function.identity()));

        return jobs.stream().map(job -> new PublicJobItem(
                job.getId(), job.getTitle(), job.getLevel(), job.getType(), job.getWorkMode(), job.getCity(),
                job.getSalaryMin(), job.getSalaryMax(), job.getDeadline(), job.getCreatedAt(),
                skills.getOrDefault(job.getId(), List.of()), summary(companies.get(job.getCompanyId())),
                scores.get(job.getId()), coverImage(job))).toList();
    }

    /** Cố ý không dùng @Transactional(readOnly = true): ghi lượt xem không được nằm trong transaction chỉ-đọc. */
    @Override
    public PublicJobDetail get(UUID jobId, AuthPrincipal viewer, boolean track) {
        Job job = jobRepository.findOne(Specification.where(visible(JobRules.today(clock))).and(equal("id", jobId)))
                .orElseThrow(() -> new ResourceNotFoundException(JOB_NOT_FOUND));
        Company company = companyRepository.findById(job.getCompanyId())
                .orElseThrow(() -> new ResourceNotFoundException(JOB_NOT_FOUND));
        List<JobSkillResponse> skills = jobSkillRepository.findByJobId(job.getId()).stream()
                .sorted(SKILL_ORDER).map(PublicJobServiceImpl::skill).toList();
        List<String> images = nonNullImages(job.getImages());
        PublicJobDetail detail = new PublicJobDetail(job.getId(), job.getTitle(), job.getPosition(), job.getLevel(),
                job.getType(), job.getQuantity(), job.getCity(), job.getAddress(), job.getWorkMode(),
                job.getSalaryMin(), job.getSalaryMax(), job.getDescription(), job.getRequirements(), job.getBenefits(),
                job.getDeadline(), job.getCreatedAt(), skills, summary(company), images);
        if (track) {
            viewRecorder.record(job.getId(), viewer == null ? null : viewer.getUserId());
        }
        return detail;
    }

    @Override
    @Transactional(readOnly = true)
    public List<PublicCompanyItem> companies() {
        Map<UUID, Long> open = openJobCounts();
        return companyRepository.findByStatus(CompanyStatus.ACTIVE).stream()
                .map(c -> new PublicCompanyItem(c.getId(), c.getName(), c.getLogoUrl(), c.getIndustry(), c.getSize(),
                        c.getCity(), open.getOrDefault(c.getId(), 0L)))
                .sorted(Comparator.comparingLong(PublicCompanyItem::openJobs).reversed()
                        .thenComparing(PublicCompanyItem::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public PublicCompanyDetail company(UUID companyId) {
        Company c = companyRepository.findById(companyId)
                .filter(found -> found.getStatus() == CompanyStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException(COMPANY_NOT_FOUND));
        List<String> images = nonNullImages(c.getImages());
        return new PublicCompanyDetail(c.getId(), c.getName(), c.getLogoUrl(), c.getIndustry(), c.getSize(),
                c.getCity(), c.getAddress(), c.getWebsite(), c.getDescription(),
                openJobCounts().getOrDefault(c.getId(), 0L), images);
    }

    private Map<UUID, Long> openJobCounts() {
        Map<UUID, Long> counts = new HashMap<>();
        for (Object[] row : jobRepository.countOpenByCompany(JobStatus.APPROVED, JobRules.today(clock))) {
            counts.put((UUID) row[0], ((Number) row[1]).longValue());
        }
        return counts;
    }

    private static JobSkillResponse skill(JobSkill s) {
        return new JobSkillResponse(s.getSkillId(), s.isRequired(), s.getMinScore());
    }

    private static String coverImage(Job job) {
        List<String> images = nonNullImages(job.getImages());
        return images.isEmpty() ? null : images.get(0);
    }

    /** Bỏ phần tử null (dữ liệu sửa tay) để trang công khai không lỗi 500. */
    private static List<String> nonNullImages(List<String> images) {
        return images == null ? List.of() : images.stream().filter(Objects::nonNull).toList();
    }

    /** Dùng chung với MatchServiceImpl (AI-01). */
    static PublicCompanySummary summary(Company c) {
        return new PublicCompanySummary(c.getId(), c.getName(), c.getLogoUrl(), c.getIndustry(), c.getSize(),
                c.getCity());
    }

    /** null/trống -> null (không lọc); còn lại viết thường, thoát ký tự LIKE và bọc %. */
    private static String likePattern(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String escaped = value.trim().toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + escaped + "%";
    }

    /** Bỏ phần tử null (khi tham số truy vấn để trống); danh sách rỗng -> null (không lọc). */
    private static List<UUID> ids(List<UUID> raw) {
        if (raw == null) {
            return null;
        }
        List<UUID> cleaned = raw.stream().filter(Objects::nonNull).toList();
        return cleaned.isEmpty() ? null : cleaned;
    }
}
