package com.rikkei.jobs.company.service.impl;

import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.company.client.CatalogSkill;
import com.rikkei.jobs.company.client.ApplicationClient;
import com.rikkei.jobs.company.client.PublicCandidateClient;
import com.rikkei.jobs.company.client.SkillCatalogClient;
import com.rikkei.jobs.company.dto.response.CandidateCardResponse;
import com.rikkei.jobs.company.dto.response.CandidateSearchResponse;
import com.rikkei.jobs.company.dto.response.MatchResponse.SkillMatchResponse;
import com.rikkei.jobs.company.entity.Job;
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

    private final PublicCandidateClient publicCandidates;
    private final SkillCatalogClient skillCatalog;
    private final ApplicationClient applications;
    private final ShortlistRepository shortlists;
    private final JobSkillRepository jobSkills;
    private final JobRepository jobs;
    private final CompanyService companies;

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

        int from = Math.min((page - 1) * size, scored.size());
        int to = Math.min(from + size, scored.size());
        List<CandidateCardResponse> items = scored.subList(from, to).stream()
            .map(s -> card(job, s.candidate(), s.result(), shortlisted.contains(s.candidate().userId()),
                authorization))
            .toList();
        return new CandidateSearchResponse(items, scored.size(), page, size, truncated, false);
    }

    private CandidateCardResponse card(Job job, PublicCandidateClient.Candidate candidate,
        MatchResult result, boolean shortlisted, String authorization) {
        boolean applied = applications.hasApplied(job.getId(), candidate.userId(), authorization);
        // invited/invitable do Task 8 đổ vào sau khi hỏi recruitment; ở đây chưa biết nên để trung tính.
        return new CandidateCardResponse(candidate.userId(), candidate.fullName(), candidate.avatarUrl(),
            candidate.headline(), candidate.program(), candidate.className(),
            result.score(), result.belowMinimum(), skills(result.met()), skills(result.missing()),
            shortlisted, false, applied, !applied, applied ? "ALREADY_APPLIED" : null);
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
