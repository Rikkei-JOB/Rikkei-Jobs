package com.rikkei.jobs.company.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.company.client.ApplicationClient;
import com.rikkei.jobs.company.client.CatalogSkill;
import com.rikkei.jobs.company.client.ProfileSkillClient;
import com.rikkei.jobs.company.client.SkillCatalogClient;
import com.rikkei.jobs.company.dto.response.JobMatchItem;
import com.rikkei.jobs.company.dto.response.MatchResponse;
import com.rikkei.jobs.company.dto.response.MatchResponse.SkillMatchResponse;
import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.Job;
import com.rikkei.jobs.company.entity.JobSkill;
import com.rikkei.jobs.company.entity.JobStatus;
import com.rikkei.jobs.company.entity.MatchScore;
import com.rikkei.jobs.company.entity.MatchScoreId;
import com.rikkei.jobs.company.repository.BatchMatchWriter;
import com.rikkei.jobs.company.repository.CompanyRepository;
import com.rikkei.jobs.company.repository.JobRepository;
import com.rikkei.jobs.company.repository.JobSkillRepository;
import com.rikkei.jobs.company.repository.MatchScoreRepository;
import com.rikkei.jobs.company.repository.PublicJobSpecifications;
import com.rikkei.jobs.company.service.CompanyService;
import com.rikkei.jobs.company.service.MatchService;
import com.rikkei.jobs.company.util.JobRules;
import com.rikkei.jobs.company.util.MatchCalculator;
import com.rikkei.jobs.company.util.MatchCalculator.JobSkillInput;
import com.rikkei.jobs.company.util.MatchCalculator.MatchResult;
import com.rikkei.jobs.company.util.MatchCalculator.SkillMatch;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * Cố ý không dùng @Transactional ở mức method: các lời gọi HTTP (profile, recruitment, danh mục) không được chạy
 * trong transaction DB; mỗi lời gọi repository tự có transaction riêng.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MatchServiceImpl implements MatchService {

    private static final String NOT_FOUND = "Không tìm thấy JD";

    private final JobRepository jobRepository;
    private final JobSkillRepository jobSkillRepository;
    private final CompanyRepository companyRepository;
    private final MatchScoreRepository matchScoreRepository;
    private final CompanyService companyService;
    private final SkillCatalogClient skillCatalog;
    private final ProfileSkillClient profileSkills;
    private final ApplicationClient applications;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final BatchMatchWriter writer;

    /** Dữ liệu vào của một kỹ năng JD; verifiedScore null = ứng viên chưa có điểm xác thực. */
    record Input(UUID skillId, boolean required, int minScore, BigDecimal verifiedScore) {
    }

    record Item(UUID skillId, String skill, boolean required, int minScore, BigDecimal candidateScore) {
    }

    record Detail(List<Input> inputs, boolean belowMinimum, List<Item> met, List<Item> missing) {
    }

    @Override
    public MatchResponse forCandidate(UUID jobId, UUID candidateId, String authorization) {
        Instant started = writer.startedAt(clock);
        Job job = jobRepository.findById(jobId).orElseThrow(() -> new ResourceNotFoundException(NOT_FOUND));
        if (job.getStatus() != JobStatus.APPROVED) {
            throw new ResourceNotFoundException(NOT_FOUND);
        }
        return getOrCompute(job, candidateId, authorization, started);
    }

    @Override
    public MatchResponse forViewer(UUID jobId, UUID userId, AuthPrincipal viewer, String authorization) {
        Instant started = writer.startedAt(clock);
        Job job = jobRepository.findById(jobId).orElseThrow(() -> new ResourceNotFoundException(NOT_FOUND));
        if (viewer.getRole() == Role.HR) {
            Company company = companyService.findMine(viewer.getUserId());
            if (!company.getId().equals(job.getCompanyId())
                    || !applications.hasApplied(jobId, userId, authorization)) {
                throw new ResourceNotFoundException(NOT_FOUND);
            }
        }
        return getOrCompute(job, userId, authorization, started);
    }

    private MatchResponse getOrCompute(Job job, UUID userId, String authorization, Instant started) {
        List<JobSkill> jobSkills = jobSkillRepository.findByJobId(job.getId());
        Map<UUID, BigDecimal> verified = profileSkills.verifiedScores(userId, authorization);
        return getOrCompute(job, userId, jobSkills, verified, new SkillNames(authorization), started).response();
    }

    @Override
    public List<JobMatchItem> topForCandidate(UUID candidateId, String authorization, int limit) {
        Instant started = writer.startedAt(clock);
        if (limit < 1 || limit > 50) {
            throw new BadRequestException("limit phải từ 1 đến 50.");
        }
        // shortcut: tính điểm cho mọi JD đang mở rồi mới cắt top; đủ cho vài trăm JD, nhiều hơn thì lọc trước bằng SQL.
        List<Job> jobs = jobRepository.findAll(PublicJobSpecifications.visible(JobRules.today(clock)));
        if (jobs.isEmpty()) {
            return List.of();
        }
        Map<UUID, BigDecimal> verified = profileSkills.verifiedScores(candidateId, authorization);
        List<UUID> jobIds = jobs.stream().map(Job::getId).toList();
        Map<UUID, List<JobSkill>> skillsByJob = jobSkillRepository.findByJobIdIn(jobIds).stream()
                .collect(Collectors.groupingBy(JobSkill::getJobId));
        Map<UUID, Company> companies = companyRepository.findAllById(
                        jobs.stream().map(Job::getCompanyId).distinct().toList())
                .stream().collect(Collectors.toMap(Company::getId, Function.identity()));
        SkillNames names = new SkillNames(authorization);

        record Ranked(Job job, Scored scored) {
        }
        return jobs.stream()
                .map(job -> new Ranked(job, getOrCompute(job, candidateId,
                        skillsByJob.getOrDefault(job.getId(), List.of()), verified, names, started)))
                .sorted(Comparator.comparingInt((Ranked r) -> r.scored().response().score()).reversed()
                        .thenComparing(r -> r.job().getCreatedAt(), Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(r -> r.job().getId()))
                .limit(limit)
                .map(r -> {
                    MatchResponse m = r.scored().response();
                    Job job = r.job();
                    return new JobMatchItem(job.getId(), job.getTitle(), job.getCity(), job.getWorkMode(),
                            job.getDeadline(), PublicJobServiceImpl.summary(companies.get(job.getCompanyId())),
                            m.score(), m.belowMinimum(), m.met(), m.missing(), fingerprint(r.scored().inputs()));
                })
                .toList();
    }

    /** Kết quả tính điểm kèm dữ liệu vào đã sắp theo skillId (để so cache và dựng fingerprint). */
    private record Scored(MatchResponse response, List<Input> inputs) {
    }

    /** Danh mục kỹ năng chỉ gọi profile-service khi thật sự phải tính lại, và tối đa một lần mỗi request. */
    private final class SkillNames {
        private final String authorization;
        private Map<UUID, String> names;

        SkillNames(String authorization) {
            this.authorization = authorization;
        }

        Map<UUID, String> get() {
            if (names == null) {
                names = new HashMap<>();
                for (CatalogSkill skill : skillCatalog.skills(authorization)) {
                    if (skill.name() != null && !skill.name().isBlank()) {
                        names.put(skill.id(), skill.name());
                    }
                }
            }
            return names;
        }
    }

    private Scored getOrCompute(Job job, UUID userId, List<JobSkill> jobSkills, Map<UUID, BigDecimal> verified,
                                SkillNames skillNames, Instant started) {
        List<Input> inputs = jobSkills.stream()
                .map(s -> new Input(s.getSkillId(), s.isRequired(), s.getMinScore(), verified.get(s.getSkillId())))
                .sorted(Comparator.comparing(Input::skillId))
                .toList();

        Optional<MatchScore> cached = matchScoreRepository.findById(new MatchScoreId(job.getId(), userId));
        if (cached.isPresent() && !cached.get().isStale()) {
            Optional<MatchResponse> hit = fromCache(cached.get(), inputs);
            if (hit.isPresent()) {
                return new Scored(hit.get(), inputs);
            }
        }

        Map<UUID, String> names = skillNames.get();
        List<JobSkillInput> calcInputs = jobSkills.stream()
                .map(s -> new JobSkillInput(s.getSkillId(),
                        names.getOrDefault(s.getSkillId(), s.getSkillId().toString()),
                        s.isRequired(), s.getMinScore()))
                .toList();
        MatchResult result = MatchCalculator.calculate(calcInputs, verified);

        Detail detail = new Detail(inputs, result.belowMinimum(), items(result.met()), items(result.missing()));
        save(job, userId, result.score(), detail, started);
        return new Scored(toResponse(result.score(), detail), inputs);
    }

    /** Băm dữ liệu vào đã sắp xếp; điểm viết dạng chuẩn để 8.0 và 8.00 cho cùng kết quả. */
    static String fingerprint(List<Input> inputs) {
        StringBuilder sb = new StringBuilder();
        for (Input i : inputs) {
            sb.append(i.skillId()).append('|').append(i.required()).append('|').append(i.minScore()).append('|')
                    .append(i.verifiedScore() == null ? "-" : i.verifiedScore().stripTrailingZeros().toPlainString())
                    .append(';');
        }
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(sb.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash, 0, 16);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private Optional<MatchResponse> fromCache(MatchScore row, List<Input> inputs) {
        Detail detail;
        try {
            detail = objectMapper.readValue(row.getDetail(), Detail.class);
        } catch (JsonProcessingException | RuntimeException e) {
            log.debug("Không đọc được detail của match_scores, tính lại", e);
            return Optional.empty();
        }
        if (detail == null || !sameInputs(detail.inputs(), inputs)) {
            return Optional.empty();
        }
        return Optional.of(toResponse(row.getScore(), detail));
    }

    private static boolean sameInputs(List<Input> stored, List<Input> current) {
        if (stored == null || stored.size() != current.size()) {
            return false;
        }
        List<Input> sorted = stored.stream().sorted(Comparator.comparing(Input::skillId)).toList();
        for (int i = 0; i < sorted.size(); i++) {
            Input a = sorted.get(i);
            Input b = current.get(i);
            if (!Objects.equals(a.skillId(), b.skillId()) || a.required() != b.required()
                    || a.minScore() != b.minScore() || !sameScore(a.verifiedScore(), b.verifiedScore())) {
                return false;
            }
        }
        return true;
    }

    private static boolean sameScore(BigDecimal a, BigDecimal b) {
        return a == null || b == null ? a == b : a.compareTo(b) == 0;
    }

    private void save(Job job, UUID userId, int score, Detail detail, Instant started) {
        try {
            String json = objectMapper.writeValueAsString(detail);
            writer.save(job.getId(), job.getVersion(), List.of(new MatchScore(job.getId(), userId, score, json, false, started)));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Không ghi được detail của match_scores", e);
        } catch (ResponseStatusException e) {
            if (e.getStatusCode() != HttpStatus.CONFLICT) throw e;
            log.debug("JD changed during matching, returning computed result without caching", e);
        } catch (DataIntegrityViolationException e) {
            log.debug("Xung đột khi lưu match_scores, vẫn trả kết quả vừa tính", e);
        }
    }

    private static List<Item> items(List<SkillMatch> matches) {
        return matches.stream()
                .map(m -> new Item(m.skillId(), m.skill(), m.required(), m.minScore(), m.candidateScore()))
                .toList();
    }

    private static MatchResponse toResponse(int score, Detail detail) {
        return new MatchResponse(score, detail.belowMinimum(), responses(detail.met()), responses(detail.missing()));
    }

    private static List<SkillMatchResponse> responses(List<Item> items) {
        return (items == null ? List.<Item>of() : items).stream()
                .map(i -> new SkillMatchResponse(i.skill(), i.required(), i.minScore(), i.candidateScore()))
                .toList();
    }
}
