package com.rikkei.jobs.company.service.impl;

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
import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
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
 * <p>Sắp theo điểm khớp nên <b>không thể</b> phân trang ở profile-service: lấy trang 1 theo thứ tự của nó rồi
 * sắp lại chỉ cho ra thứ tự đúng trong phạm vi trang đó. Vì vậy lấy cả tập, tính điểm, sắp, rồi mới cắt trang.
 * Điểm tính tại chỗ và <b>không</b> ghi vào bảng đệm match_scores của DN-06: bảng đó đánh khoá theo từng cặp
 * (JD, ứng viên) và phục vụ màn chi tiết; đổ hàng trăm hàng vào mỗi lần HR kéo thanh lọc là ghi thừa vô ích.
 */
@Service
@RequiredArgsConstructor
public class CandidateSourcingServiceImpl implements CandidateSourcingService {

    /** HR quan tâm người đang trong quy trình, nên đơn đã rút không nằm trong bất kỳ khoá nào. */
    private static final Map<String, Long> ZERO_COUNTS = Map.of("SUBMITTED", 0L, "SCREENING", 0L,
        "INTERVIEW", 0L, "OFFER", 0L, "HIRED", 0L, "REJECTED", 0L);

    private final PublicCandidateClient publicCandidates;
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

    @Override
    @Transactional(readOnly = true)
    public CandidateSearchResponse search(UUID hrUserId, UUID jobId, Integer minScore, List<UUID> skillIds,
        int page, int size, String authorization) {
        validatePaging(page, size);
        if (minScore != null && (minScore < 0 || minScore > 100)) {
            throw new BadRequestException("minScore phải từ 0 đến 100.");
        }
        Job job = ownJob(hrUserId, jobId);
        List<JobSkill> required = jobSkills.findByJobId(job.getId());
        if (required.isEmpty()) {
            // Không có kỹ năng thì mọi điểm đều 0 và trang vô nghĩa; đừng làm phiền profile-service.
            return new CandidateSearchResponse(List.of(), 0, page, size, false, true);
        }

        Set<UUID> filter = skillIds == null ? Set.of() : new LinkedHashSet<>(skillIds);
        PublicCandidateClient.Result found = publicCandidates.search(filter, Set.of(), authorization);
        return build(job, required, found.items(), found.truncated(), minScore, page, size, authorization);
    }

    @Override
    @Transactional(readOnly = true)
    public CandidateSearchResponse shortlist(UUID hrUserId, UUID jobId, int page, int size,
        String authorization) {
        validatePaging(page, size);
        Job job = ownJob(hrUserId, jobId);
        List<UUID> userIds = shortlists.findByJobId(job.getId(),
                org.springframework.data.domain.Pageable.unpaged()).getContent().stream()
            .map(com.rikkei.jobs.company.entity.Shortlist::getUserId).toList();
        if (userIds.isEmpty()) {
            return new CandidateSearchResponse(List.of(), 0, page, size, false, false);
        }
        List<JobSkill> required = jobSkills.findByJobId(job.getId());
        PublicCandidateClient.Result found =
            publicCandidates.search(Set.of(), new LinkedHashSet<>(userIds), authorization);
        return build(job, required, found.items(), false, null, page, size, authorization);
    }

    private CandidateSearchResponse build(Job job, List<JobSkill> required,
        List<PublicCandidateClient.Candidate> candidates, boolean truncated, Integer minScore,
        int page, int size, String authorization) {

        List<JobSkillInput> inputs = toInputs(required, authorization);
        Set<UUID> shortlisted = new HashSet<>(shortlists.findShortlistedUserIds(job.getId(),
            candidates.stream().map(PublicCandidateClient.Candidate::userId).toList()));

        record Scored(PublicCandidateClient.Candidate candidate, MatchResult result) {}
        List<Scored> scored = candidates.stream()
            .map(c -> new Scored(c, MatchCalculator.calculate(inputs, c.verifiedScores())))
            .filter(s -> minScore == null || s.result().score() >= minScore)
            // Điểm bằng nhau thì theo tên rồi theo id, để thứ tự ổn định giữa các lần gọi.
            .sorted(Comparator.comparingInt((Scored s) -> s.result().score()).reversed()
                .thenComparing(s -> s.candidate().fullName() == null ? "" : s.candidate().fullName(),
                    String.CASE_INSENSITIVE_ORDER)
                .thenComparing(s -> s.candidate().userId()))
            .toList();

        // (page - 1) * size tràn kiểu int khi page rất lớn; ép sang long rồi mới cắt về kích thước tập.
        int from = (int) Math.min((long) (page - 1) * size, scored.size());
        int to = (int) Math.min((long) from + size, scored.size());
        List<Scored> visible = scored.subList(from, to);

        // Chỉ hỏi recruitment về những người đang hiện trên trang, và hỏi đúng một lần cho cả trang.
        InvitationClient.InvitabilityResult permission = visible.isEmpty()
            ? new InvitationClient.InvitabilityResult(Map.of(), false)
            : invitations.invitability(new InvitationClient.InvitabilityRequest(job.getCompanyId(),
                job.getId(), job.getLevel() == null ? null : job.getLevel().name(),
                visible.stream().map(s -> s.candidate().userId()).toList()), authorization);

        List<CandidateCardResponse> items = visible.stream()
            .map(s -> card(s.candidate(), s.result(), shortlisted.contains(s.candidate().userId()),
                permission.byUser().get(s.candidate().userId()), permission.quotaFull()))
            .toList();
        return new CandidateSearchResponse(items, scored.size(), page, size, truncated, false);
    }

    /**
     * Thứ tự lý do giữ nguyên tinh thần của gate: nói về chính ứng viên trước khi nói về JD, nhưng
     * mọi lý do thuộc về quyền riêng tư của ứng viên vẫn chỉ là một chữ NOT_ACCEPTING.
     */
    private CandidateCardResponse card(PublicCandidateClient.Candidate candidate, MatchResult result,
        boolean shortlisted, InvitationClient.Invitability permission, boolean quotaFull) {
        boolean applied = permission != null && permission.applied();
        boolean invited = permission != null && "ALREADY_INVITED".equals(permission.reason());
        String reason = null;
        if (applied) {
            reason = "ALREADY_APPLIED";
        } else if (result.score() < properties.getInvite().getMinMatchScore()) {
            reason = "LOW_MATCH";
        } else if (invited) {
            reason = "ALREADY_INVITED";
        } else if (quotaFull) {
            // Hạn mức là chuyện của JD: nói thẳng để HR khỏi viết xong 50 ký tự mới bị từ chối.
            reason = "QUOTA_FULL";
        } else if (permission != null && !permission.invitable()) {
            reason = permission.reason();
        }
        return new CandidateCardResponse(candidate.userId(), candidate.fullName(), candidate.avatarUrl(),
            candidate.headline(), candidate.program(), candidate.className(),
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
                row == null ? 0 : row.appliedFromInviteCount());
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

    private List<JobSkillInput> toInputs(List<JobSkill> required, String authorization) {
        Map<UUID, String> names = new HashMap<>();
        for (CatalogSkill skill : skillCatalog.skills(authorization)) {
            if (skill.name() != null && !skill.name().isBlank()) {
                names.put(skill.id(), skill.name());
            }
        }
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

    private static void validatePaging(int page, int size) {
        if (page < 1 || size < 1 || size > 100) {
            throw new BadRequestException("page phải từ 1, size từ 1 đến 100.");
        }
    }

    /** JD của công ty khác và id không tồn tại cho cùng một lỗi 404, như DN-02. Mọi trạng thái JD đều tìm được. */
    private Job ownJob(UUID hrUserId, UUID jobId) {
        return jobs.findByIdAndCompanyId(jobId, companies.findMine(hrUserId).getId())
            .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy JD"));
    }
}
