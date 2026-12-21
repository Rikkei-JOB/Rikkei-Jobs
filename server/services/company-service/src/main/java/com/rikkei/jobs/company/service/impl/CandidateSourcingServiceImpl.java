package com.rikkei.jobs.company.service.impl;

import static com.rikkei.jobs.common.privacy.PublicContactRedactor.redact;

import com.rikkei.jobs.company.repository.CandidateIndexRepository;
import com.rikkei.jobs.company.util.MatchDetail;
import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.company.client.CatalogSkill;
import com.rikkei.jobs.company.client.ApplicationClient;
import com.rikkei.jobs.company.client.ApplicationStatsClient;
import com.rikkei.jobs.company.client.InvitationClient;
import com.rikkei.jobs.company.client.PublicCandidateClient;
import com.rikkei.jobs.company.client.SkillCatalogClient;
import com.rikkei.jobs.company.dto.response.CandidateCardResponse;
import com.rikkei.jobs.company.dto.response.CandidateSearchResponse;
import com.rikkei.jobs.company.dto.response.InviteCreatedResponse;
import com.rikkei.jobs.company.dto.response.JobApplicationStatsResponse;
import com.rikkei.jobs.company.dto.response.MatchResponse.SkillMatchResponse;
import com.rikkei.jobs.company.config.AppProperties;
import com.rikkei.jobs.company.config.exception.CompanyErrorCode;
import com.rikkei.jobs.company.config.exception.CompanyException;
import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.entity.Job;
import com.rikkei.jobs.company.entity.JobStatus;
import com.rikkei.jobs.company.entity.JobSkill;
import com.rikkei.jobs.company.repository.JobRepository;
import com.rikkei.jobs.company.repository.JobSkillRepository;
import com.rikkei.jobs.company.repository.ShortlistRepository;
import com.rikkei.jobs.company.service.CandidateSourcingService;
import com.rikkei.jobs.company.service.CompanyService;
import com.rikkei.jobs.company.util.MatchCalculator;
import com.rikkei.jobs.company.util.MatchCalculator.JobSkillInput;
import com.rikkei.jobs.company.util.MatchCalculator.MatchResult;
import com.rikkei.jobs.company.util.MatchCalculator.SkillMatch;
import com.rikkei.jobs.company.util.JobRules;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * DN-03: company-service trả lời câu hỏi "người này có hợp không".
 *
 * <p>NT-16: trước đây mỗi lần tìm lấy cả tập ứng viên công khai từ profile-service (trần 500), tính điểm trong bộ nhớ
 * rồi mới cắt trang. Nay company-service giữ bản sao ứng viên công khai ({@link CandidateIndexService}) và dùng
 * match_scores của DN-06 làm bộ đệm điểm khớp: mỗi lần tìm chỉ tính lại dòng stale hoặc chưa có, rồi đọc đúng một trang
 * bằng SQL có chỉ mục (job_id, score DESC). Bộ lọc, thứ tự và thẻ ứng viên giữ nguyên như DN-03.
 */
@Service
@RequiredArgsConstructor
public class CandidateSourcingServiceImpl implements CandidateSourcingService {

    /** HR quan tâm người đang trong quy trình, nên đơn đã rút không nằm trong bất kỳ khoá nào. */
    private static final Map<String, Long> ZERO_COUNTS = Map.of("SUBMITTED", 0L, "SCREENING", 0L,
        "INTERVIEW", 0L, "OFFER", 0L, "HIRED", 0L, "REJECTED", 0L);

    /** NT-16: size tối đa của một trang tìm ứng viên. */
    private static final int MAX_PAGE_SIZE = 50;
    private static final int MAX_QUERY_LENGTH = 100;
    /** NT-08: trần số dòng một lần xuất Excel (đủ cho 1.000 hồ sơ của NT-16). */
    static final int MAX_EXPORT_ROWS = 1000;
    /** Số người mỗi lượt khi xuất: MAX_EXPORT_ROWS phải chia hết cho số này. */
    static final int EXPORT_BATCH = 100;

    private final PublicCandidateClient publicCandidates;
    private final CandidateIndexService candidateIndex;
    private final CandidateIndexRepository indexRepository;
    private final SkillCatalogClient skillCatalog;
    private final ApplicationClient applications;
    private final InvitationClient invitations;
    private final ApplicationStatsClient applicationStats;
    private final ShortlistRepository shortlists;
    private final JobSkillRepository jobSkills;
    private final JobRepository jobs;
    private final CompanyService companies;
    private final AppProperties properties;
    private final Clock clock;
    private final CandidateExcelExporter excel;

    /**
     * Không gắn @Transactional: đồng bộ bản sao gọi HTTP sang profile-service và tự mở transaction cho từng lô ghi.
     */
    @Override
    public CandidateSearchResponse search(UUID hrUserId, UUID jobId, Integer minScore, List<UUID> skillIds,
        String query, int page, int size, String authorization) {
        validatePaging(page, size);
        String q = validFilters(minScore, query);
        Job job = ownJob(hrUserId, jobId);
        List<JobSkill> required = jobSkills.findByJobId(job.getId());
        if (required.isEmpty()) {
            // Không có kỹ năng thì mọi điểm đều 0 và trang vô nghĩa; đừng làm phiền profile-service.
            return new CandidateSearchResponse(List.of(), 0, page, size, false, true);
        }
        return build(job, required,
            new CandidateIndexRepository.Filter(job.getId(), minScore, skillThresholds(skillIds, required), q, false),
            page, size, authorization);
    }

    /**
     * Cùng bộ lọc và thứ tự với {@link #search}, đọc theo lượt {@link #EXPORT_BATCH} người. Mỗi lượt hỏi recruitment một
     * lần cho cả lượt: một lần cho cả 1.000 người thì recruitment (đang tra từng người, BUG-12) vượt timeout 5 giây;
     * lượt 50 như màn tìm thì tốn 20 lần gọi.
     */
    @Override
    public CandidateExport exportCandidates(UUID hrUserId, UUID jobId, Integer minScore, List<UUID> skillIds,
        String query, String authorization) {
        String q = validFilters(minScore, query);
        Job job = ownJob(hrUserId, jobId);
        List<JobSkill> required = jobSkills.findByJobId(job.getId());
        List<CandidateCardResponse> rows = new java.util.ArrayList<>();
        long total = 0;
        if (!required.isEmpty()) {
            CandidateIndexRepository.Filter filter = new CandidateIndexRepository.Filter(job.getId(), minScore,
                skillThresholds(skillIds, required), q, false);
            for (int page = 1; rows.size() < MAX_EXPORT_ROWS; page++) {
                CandidateSearchResponse batch = build(job, required, filter, page, EXPORT_BATCH, authorization);
                total = batch.total();
                rows.addAll(batch.items());
                if (batch.items().size() < EXPORT_BATCH || rows.size() >= total) {
                    break;
                }
            }
        }
        return new CandidateExport("ung-vien-" + job.getId() + ".xlsx", excel.export(job.getTitle(), rows),
            rows.size(), total > rows.size());
    }

    @Override
    public CandidateSearchResponse shortlist(UUID hrUserId, UUID jobId, int page, int size,
        String authorization) {
        validatePaging(page, size);
        Job job = ownJob(hrUserId, jobId);
        if (shortlists.findByJobId(job.getId(), org.springframework.data.domain.PageRequest.of(0, 1)).isEmpty()) {
            return new CandidateSearchResponse(List.of(), 0, page, size, false, false);
        }
        List<JobSkill> required = jobSkills.findByJobId(job.getId());
        // Người đã gỡ hồ sơ xuống không còn trong bản sao nên tự rời tab Quan tâm, như DN-03.
        return build(job, required, new CandidateIndexRepository.Filter(job.getId(), null, Map.of(), null, true),
            page, size, authorization);
    }

    private CandidateSearchResponse build(Job job, List<JobSkill> required, CandidateIndexRepository.Filter filter,
        int page, int size, String authorization) {
        candidateIndex.sync(authorization);
        candidateIndex.refreshScores(job.getId(), job.getVersion(), required, () -> skillNames(authorization));

        long total = indexRepository.count(filter);
        // (page - 1) * size tràn kiểu int khi page rất lớn: tính bằng long, quá tổng thì khỏi truy vấn trang.
        long offset = (long) (page - 1) * size;
        List<CandidateIndexRepository.CardRow> rows = offset >= total ? List.of()
            : indexRepository.page(filter, offset, size);

        record Scored(PublicCandidateClient.Candidate candidate, MatchResult result) {}
        List<Scored> visible = rows.stream()
            .map(row -> new Scored(new PublicCandidateClient.Candidate(row.userId(), row.fullName(), row.avatarUrl(),
                    row.headline(), row.program(), row.className(), Map.of()),
                MatchDetail.toResult(row.score(), candidateIndex.readDetail(row.detail()))))
            .toList();
        Set<UUID> shortlisted = visible.isEmpty() ? Set.of() : new HashSet<>(shortlists.findShortlistedUserIds(
            job.getId(), visible.stream().map(s -> s.candidate().userId()).toList()));

        // Chỉ hỏi recruitment về những người đang hiện trên trang, và hỏi đúng một lần cho cả trang.
        InvitationClient.InvitabilityResult permission = permissions(job,
            visible.stream().map(s -> s.candidate().userId()).toList(), authorization);

        List<CandidateCardResponse> items = visible.stream()
            .map(s -> card(s.candidate(), s.result(), shortlisted.contains(s.candidate().userId()),
                permission.byUser().get(s.candidate().userId()), permission.quotaFull()))
            .toList();
        return new CandidateSearchResponse(items, total, page, size, false, false);
    }

    /**
     * Thứ tự lý do giữ nguyên tinh thần của gate: nói về chính ứng viên trước khi nói về JD, nhưng
     * mọi lý do thuộc về quyền riêng tư của ứng viên vẫn chỉ là một chữ NOT_ACCEPTING.
     */
    private InvitationClient.InvitabilityResult permissions(Job job, List<UUID> users, String authorization) {
        if (!users.isEmpty()) {
            try {
                return invitations.invitability(new InvitationClient.InvitabilityRequest(job.getCompanyId(),
                    job.getId(), job.getLevel() == null ? null : job.getLevel().name(), users), authorization);
            } catch (CompanyException ex) {
                if (ex.getCode() != CompanyErrorCode.EXTERNAL_UNAVAILABLE) throw ex;
                // Vẫn hiển thị kết quả, nhưng không cho phép mời khi chưa kiểm tra được quyền.
            }
        }
        return new InvitationClient.InvitabilityResult(Map.of(), false);
    }

    private CandidateCardResponse card(PublicCandidateClient.Candidate candidate, MatchResult result,
        boolean shortlisted, InvitationClient.Invitability permission, boolean quotaFull) {
        boolean applied = permission != null && permission.applied();
        boolean invited = permission != null && "ALREADY_INVITED".equals(permission.reason());
        String reason = null;
        if (permission == null) {
            reason = quotaFull ? "QUOTA_FULL" : "UNKNOWN";
        } else if (applied) {
            reason = "ALREADY_APPLIED";
        } else if (result.score() < properties.getInvite().getMinMatchScore()) {
            reason = "LOW_MATCH";
        } else if (invited) {
            reason = "ALREADY_INVITED";
        } else if (quotaFull) {
            // Hạn mức là chuyện của JD: nói thẳng để HR khỏi viết xong 50 ký tự mới bị từ chối.
            reason = "QUOTA_FULL";
        } else if (!permission.invitable()) {
            reason = permission.reason() == null ? "UNKNOWN" : permission.reason();
        }
        return new CandidateCardResponse(candidate.userId(), redact(candidate.fullName()), candidate.avatarUrl(),
            redact(candidate.headline()), candidate.program(), candidate.className(),
            result.score(), result.belowMinimum(), skills(result.met()), skills(result.missing()),
            shortlisted, invited, applied, reason == null, reason);
    }

    @Override
    @Transactional(readOnly = true)
    public InviteCreatedResponse invite(UUID hrUserId, UUID jobId, UUID candidateId, String message,
        String authorization) {
        Company company = companies.findMine(hrUserId);
        if (company.getStatus() == CompanyStatus.LOCKED) {
            throw new CompanyException(CompanyErrorCode.COMPANY_LOCKED);
        }
        Job job = jobs.findByIdAndCompanyId(jobId, company.getId())
            .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy JD"));

        int length = message == null ? 0 : message.codePointCount(0, message.length());
        // Đếm theo ký tự, không phải byte: 50 ký tự tiếng Việt có dấu là hơn 50 byte UTF-8.
        if (message == null || message.isBlank()
            || length < properties.getInvite().getMessageMin()
            || length > properties.getInvite().getMessageMax()) {
            throw new BadRequestException("Lời nhắn phải từ " + properties.getInvite().getMessageMin()
                + " đến " + properties.getInvite().getMessageMax() + " ký tự.");
        }
        if (!openForInvites(job)) {
            throw new CompanyException(CompanyErrorCode.INVITE_JOB_NOT_OPEN);
        }
        if (applications.hasApplied(job.getId(), candidateId, authorization)) {
            throw new CompanyException(CompanyErrorCode.INVITE_ALREADY_APPLIED);
        }

        // Một lời gọi vừa kiểm ứng viên còn công khai hay không, vừa lấy điểm kỹ năng để tính điểm khớp.
        // HR hoàn toàn có thể giữ userId từ lần tìm trước, sau khi ứng viên đã gỡ hồ sơ xuống.
        PublicCandidateClient.Candidate candidate =
            publicCandidates.search(Set.of(), Set.of(candidateId), authorization).items().stream()
                .filter(c -> c.userId().equals(candidateId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy ứng viên"));

        List<JobSkill> required = jobSkills.findByJobId(job.getId());
        MatchResult result = MatchCalculator.calculate(toInputs(required, authorization),
            candidate.verifiedScores());
        if (result.score() < properties.getInvite().getMinMatchScore()) {
            throw new CompanyException(CompanyErrorCode.INVITE_LOW_MATCH);
        }

        InvitationClient.Created created = invitations.create(new InvitationClient.CreateRequest(
            job.getId(), candidateId, company.getId(), company.getName(), job.getTitle(),
            job.getLevel() == null ? null : job.getLevel().name(), job.getDeadline(), message,
            result.score(), hrUserId), authorization);
        return new InviteCreatedResponse(created.invitationId(), created.status());
    }

    @Override
    @Transactional(readOnly = true)
    public JobApplicationStatsResponse applicationStats(UUID hrUserId, String authorization) {
        Company company = companies.findMine(hrUserId);
        List<Job> own = jobs.findByCompanyIdOrderByUpdatedAtDesc(company.getId());
        if (own.isEmpty()) {
            return new JobApplicationStatsResponse(List.of());
        }
        // Chỉ hỏi về JD của chính công ty mình; recruitment không được dùng để dò JD của công ty khác.
        Map<UUID, ApplicationStatsClient.JobStats> stats =
            applicationStats.statsFor(own.stream().map(Job::getId).toList(), authorization);
        List<JobApplicationStatsResponse.Item> items = own.stream().map(job -> {
            ApplicationStatsClient.JobStats row = stats.get(job.getId());
            return new JobApplicationStatsResponse.Item(job.getId(), job.getTitle(),
                job.getStatus() == null ? null : job.getStatus().name(), job.getDeadline(),
                row == null ? ZERO_COUNTS : row.counts(),
                row == null ? 0 : row.invitedCount(),
                row == null ? 0 : row.appliedFromInviteCount(),
                row == null ? 0 : row.totalApplications());
        }).toList();
        return new JobApplicationStatsResponse(items);
    }

    /** Chỉ JD đã duyệt và còn hạn mới mời được; hạn tính theo giờ Việt Nam như mọi chỗ khác của DN-02. */
    private boolean openForInvites(Job job) {
        if (job.getStatus() != JobStatus.APPROVED || job.getDeadline() == null) {
            return false;
        }
        LocalDate today = JobRules.today(clock);
        return !job.getDeadline().isBefore(today);
    }

    /**
     * "Đạt" một kỹ năng đã chọn: kỹ năng JD yêu cầu thì điểm xác thực ≥ điểm tối thiểu của JD (khớp cột "Đạt" trên thẻ),
     * kỹ năng JD không yêu cầu thì chỉ cần có điểm xác thực. Trùng lặp bị bỏ, giữ thứ tự chọn.
     */
    private static Map<UUID, BigDecimal> skillThresholds(List<UUID> skillIds, List<JobSkill> required) {
        if (skillIds == null || skillIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, Integer> jobMin = new HashMap<>();
        required.forEach(s -> jobMin.put(s.getSkillId(), s.getMinScore()));
        Map<UUID, BigDecimal> thresholds = new LinkedHashMap<>();
        for (UUID skillId : new LinkedHashSet<>(skillIds)) {
            Integer min = jobMin.get(skillId);
            thresholds.put(skillId, min == null ? new BigDecimal("0.000001") : BigDecimal.valueOf(min));
        }
        return thresholds;
    }

    private Map<UUID, String> skillNames(String authorization) {
        Map<UUID, String> names = new HashMap<>();
        for (CatalogSkill skill : skillCatalog.skills(authorization)) {
            if (skill.name() != null && !skill.name().isBlank()) {
                names.put(skill.id(), skill.name());
            }
        }
        return names;
    }

    private List<JobSkillInput> toInputs(List<JobSkill> required, String authorization) {
        Map<UUID, String> names = skillNames(authorization);
        return required.stream()
            .map(s -> new JobSkillInput(s.getSkillId(),
                names.getOrDefault(s.getSkillId(), s.getSkillId().toString()),
                s.isRequired(), s.getMinScore()))
            .toList();
    }

    private static List<SkillMatchResponse> skills(List<SkillMatch> matches) {
        return matches.stream()
            .map(m -> new SkillMatchResponse(m.skill(), m.required(), m.minScore(), m.candidateScore()))
            .toList();
    }

    /** Kiểm minScore và từ khoá như màn tìm; trả từ khoá đã cắt khoảng trắng. */
    private static String validFilters(Integer minScore, String query) {
        if (minScore != null && (minScore < 0 || minScore > 100)) {
            throw new BadRequestException("minScore phải từ 0 đến 100.");
        }
        String q = query == null ? null : query.strip();
        if (q != null && q.length() > MAX_QUERY_LENGTH) {
            throw new BadRequestException("Từ khoá tìm tối đa " + MAX_QUERY_LENGTH + " ký tự.");
        }
        return q;
    }

    private static void validatePaging(int page, int size) {
        if (page < 1 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new BadRequestException("page phải từ 1, size từ 1 đến " + MAX_PAGE_SIZE + ".");
        }
    }

    /** JD của công ty khác và id không tồn tại cho cùng một lỗi 404, như DN-02. Mọi trạng thái JD đều tìm được. */
    private Job ownJob(UUID hrUserId, UUID jobId) {
        return jobs.findByIdAndCompanyId(jobId, companies.findMine(hrUserId).getId())
            .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy JD"));
    }
}
