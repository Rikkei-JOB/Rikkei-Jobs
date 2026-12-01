package com.rikkei.jobs.company.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.common.config.security.principle.*;
import com.rikkei.jobs.company.client.*;
import com.rikkei.jobs.company.dto.response.MatchBatchResponse;
import com.rikkei.jobs.company.entity.*;
import com.rikkei.jobs.company.repository.*;
import com.rikkei.jobs.company.service.CompanyService;
import com.rikkei.jobs.company.util.MatchCalculator;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class BatchMatchService {
    private final JobRepository jobs;
    private final JobSkillRepository skills;
    private final MatchScoreRepository cache;
    private final CompanyService companies;
    private final ApplicationClient applications;
    private final ProfileSkillClient profiles;
    private final SkillCatalogClient catalog;
    private final BatchMatchWriter writer;
    private final ObjectMapper mapper;
    private final Clock clock;

    private Job authorize(UUID jobId, List<UUID> ids, AuthPrincipal viewer, String authorization) {
        if (ids == null || ids.size() > 100 || ids.stream().anyMatch(Objects::isNull)) throw new IllegalArgumentException("Invalid userIds");
        if (viewer == null || (viewer.getRole() != Role.HR && viewer.getRole() != Role.STAFF)) {
            throw new org.springframework.security.access.AccessDeniedException("Recruiter role required");
        }
        Job job = jobs.findById(jobId).orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy JD"));
        if (viewer.getRole() == Role.HR && !companies.findMine(viewer.getUserId()).getId().equals(job.getCompanyId())) {
            throw new ResourceNotFoundException("Không tìm thấy JD");
        }
        if (!ids.isEmpty() && !applications.members(jobId, ids, authorization).containsAll(ids)) {
            throw new ResourceNotFoundException("Không tìm thấy đơn ứng tuyển");
        }
        return job;
    }
    public MatchBatchResponse cached(UUID jobId, List<UUID> ids, AuthPrincipal viewer, String authorization) {
        authorize(jobId, ids, viewer, authorization);
        return read(jobId, ids);
    }
    private MatchBatchResponse read(UUID jobId, List<UUID> ids) {
        if (ids.isEmpty()) return new MatchBatchResponse(List.of());
        return new MatchBatchResponse(cache.findAllByJobIdAndUserIdIn(jobId, ids).stream()
            .sorted(Comparator.comparing(MatchScore::getUserId))
            .map(row -> new MatchBatchResponse.Item(row.getUserId(),row.getScore(),row.getComputedAt(),row.isStale())).toList());
    }
    public MatchBatchResponse refresh(UUID jobId, List<UUID> requested, AuthPrincipal viewer, String authorization) {
        // Timestamp precedes all I/O: a slower old request cannot overwrite a newer completed refresh.
        Instant started = writer.startedAt(clock);
        List<UUID> ids = requested.stream().distinct().toList();
        Job job = authorize(jobId, requested, viewer, authorization);
        if (ids.isEmpty()) return new MatchBatchResponse(List.of());
        List<JobSkill> jobSkills = skills.findByJobId(jobId);
        Map<UUID, Map<UUID, BigDecimal>> verified = profiles.verifiedScoresBatch(ids, authorization);
        Map<UUID,String> names = new HashMap<>();
        for (CatalogSkill skill : catalog.skills(authorization)) if (skill.name() != null) names.put(skill.id(),skill.name());
        var inputs = jobSkills.stream().map(s -> new MatchCalculator.JobSkillInput(s.getSkillId(),
            names.getOrDefault(s.getSkillId(),s.getSkillId().toString()),s.isRequired(),s.getMinScore())).toList();
        List<MatchScore> rows = new ArrayList<>();
        for (UUID id : ids) {
            Map<UUID,BigDecimal> scores = verified.getOrDefault(id,Map.of());
            var result = MatchCalculator.calculate(inputs,scores);
            var detail = new MatchServiceImpl.Detail(jobSkills.stream()
                .map(s -> new MatchServiceImpl.Input(s.getSkillId(),s.isRequired(),s.getMinScore(),scores.get(s.getSkillId())))
                .sorted(Comparator.comparing(MatchServiceImpl.Input::skillId)).toList(), result.belowMinimum(),
                result.met().stream().map(m -> new MatchServiceImpl.Item(m.skillId(),m.skill(),m.required(),m.minScore(),m.candidateScore())).toList(),
                result.missing().stream().map(m -> new MatchServiceImpl.Item(m.skillId(),m.skill(),m.required(),m.minScore(),m.candidateScore())).toList());
            try { rows.add(new MatchScore(jobId,id,result.score(),mapper.writeValueAsString(detail),false,started)); }
            catch (JsonProcessingException e) { throw new IllegalStateException("Cannot serialize match detail",e); }
        }
        writer.save(jobId,job.getVersion(),rows);
        return read(jobId,ids);
    }
}
