package com.rikkei.jobs.recruitment.service;

import com.rikkei.jobs.common.pagination.PageBounds;

import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.common.config.exception.ForbiddenException;
import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.common.dto.response.PageResponse;
import com.rikkei.jobs.recruitment.client.IdentityCandidateClient;
import com.rikkei.jobs.recruitment.client.CandidateContactClient;
import com.rikkei.jobs.recruitment.client.CandidateIdentity;
import com.rikkei.jobs.recruitment.client.JobMatchClient;
import com.rikkei.jobs.recruitment.config.RecruitmentDependencyException;
import com.rikkei.jobs.recruitment.dto.request.OnboardingFilter;
import com.rikkei.jobs.recruitment.dto.response.*;
import com.rikkei.jobs.recruitment.entity.*;
import com.rikkei.jobs.recruitment.repository.*;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service @RequiredArgsConstructor
public class HrApplicationReadService {
    private final ApplicationRepository applications;
    private final ApplicationStatusHistoryRepository histories;
    private final InterviewRoundRepository rounds;
    private final InterviewRoundRevisionRepository revisions;
    private final IdentityCandidateClient identities;
    private final CandidateContactClient contacts;
    private final MatchLookupService matches;
    private final ApplicationReadAccessService access;
    private final HrTransitionPolicy policy;
    private final OfferRepository offers;
    private final EmploymentRecordReadService employmentRecords;
    private final InterviewQueryService interviewQueries;

    @Transactional(readOnly = true)
    public HrApplicationDetailResponse detail(AuthPrincipal actor, UUID id, String bearer) {
        var application = access.findReadable(actor,id);
        var identity = identities.get(application.getUserId());
        var candidate = actor.getRole() == Role.HR
            ? new CandidateIdentity(identity.userId(), identity.fullName(), null, null)
            : new CandidateIdentity(identity.userId(), identity.fullName(), identity.email(),
                contacts.phone(application.getUserId(), bearer));
        // DN-06 authorizes HR and STAFF, but not ADMIN. ADMIN can inspect the workflow without a match lookup.
        var match = actor.getRole() == Role.ADMIN ? new MatchLookupResponse(MatchStatus.NOT_REQUESTED,null)
            : matches.lookup(application.getJobId(), application.getUserId(), bearer);
        var roundEntities = rounds.findByApplicationIdOrderByRoundNoAsc(id);
        var roundIds = roundEntities.stream().map(InterviewRound::getId).toList();
        boolean recruitingReader = actor.getRole() == Role.HR || actor.getRole() == Role.STAFF;
        var slotData = recruitingReader ? interviewQueries.slotMap(roundIds) : java.util.Map.<UUID,java.util.List<InterviewSlotResponse>>of();
        var scheduleData = recruitingReader ? interviewQueries.scheduleMap(roundIds) : java.util.Map.<UUID,InterviewScheduleResponse>of();
        var roundData = roundEntities.stream()
            .map(r -> new InterviewRoundResponse(r.getId(), r.getApplicationId(), r.getRoundNo(), r.getName(),
                r.getInterviewerEmail(), r.getScheduledAt(), r.getResult(), r.getScore(), r.getNote(), r.getCreatedAt(), slotData.getOrDefault(r.getId(), java.util.List.of()), scheduleData.get(r.getId()),r.getSlotMutationId())).toList();
        var revisionData = revisions.findByApplicationIdOrderByCreatedAtAscIdAsc(id).stream()
            .map(r -> new InterviewRoundRevisionResponse(r.getId(), r.getRoundId(), r.getActorId(), r.getOldResult(),
                r.getNewResult(), r.getOldScore(), r.getNewScore(), r.getOldNote(), r.getNewNote(), r.getCreatedAt(), r.getReason())).toList();
        var historyData = histories.findByApplicationIdOrderByCreatedAtAscIdAsc(id).stream()
            .map(h -> new ApplicationHistoryResponse(h.getId(), h.getFromStatus(), h.getToStatus(),
                h.getActorId(), h.getNote(), h.getCreatedAt())).toList();
        return new HrApplicationDetailResponse(id, application.getJobId(), application.getJobTitle(),
            application.getCompanyId(), application.getCompanyName(), application.getStatus(),
            application.getCreatedAt(), application.getUpdatedAt(), candidate, application.getCvId(),
            application.getCvSnapshotUrl(), application.getCoverLetter(), match.match(), roundData, revisionData,
            historyData, actor.getRole() == Role.HR ? policy.allowedFrom(application.getStatus()) : java.util.Set.of(),
            recruitingReader ? offers.findByApplicationId(id).map(OfferResponse::from).orElse(null) : null,
            recruitingReader ? employmentRecords.confirmedAt(application) : null, match.matchStatus(),
            recruitingReader ? offers.findByApplicationIdOrderByVersionDesc(id).stream().map(OfferResponse::from).toList() : java.util.List.of());
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResponse<HrApplicationSummaryResponse> listHr(AuthPrincipal actor, UUID jobId,
        ApplicationStatus status, int page, int size, String q, OnboardingFilter onboarding) {
        if (actor == null || actor.getRole() != Role.HR || actor.getCompanyId() == null)
            throw new ForbiddenException("Chỉ HR được xem đơn của công ty.");
        if (onboarding != null && status != null && status != ApplicationStatus.HIRED)
            throw new BadRequestException("Chỉ lọc xác nhận đi làm cho hồ sơ đã nhận offer.");
        return list(actor.getCompanyId(), jobId, onboarding == null ? status : ApplicationStatus.HIRED,
            page, size, q, onboarding == null ? null : onboarding == OnboardingFilter.CONFIRMED, true);
    }

    @Transactional(readOnly = true)
    public PageResponse<HrApplicationSummaryResponse> listStaff(AuthPrincipal actor, UUID companyId,
        UUID jobId, ApplicationStatus status, int page, int size) {
        if (actor == null || (actor.getRole() != Role.STAFF && actor.getRole() != Role.ADMIN))
            throw new ForbiddenException("Chỉ STAFF hoặc ADMIN được xem toàn bộ đơn.");
        return list(companyId, jobId, status, page, size, null, null, actor.getRole() == Role.STAFF);
    }

    private PageResponse<HrApplicationSummaryResponse> list(UUID companyId, UUID jobId,
        ApplicationStatus status, int page, int size, String q, Boolean onboardConfirmed, boolean includeConfirmation) {
        if (q != null && q.length() > 200) throw new BadRequestException("Từ khóa tối đa 200 ký tự.");
        String query = normalizeSearch(q);
        if (page < 1 || size < 1 || size > 100) throw new BadRequestException("page/size không hợp lệ.");
        var pageable = PageRequest.of(PageBounds.index(page, size), size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
        Page<Application> result;
        Map<UUID, CandidateIdentity> candidates;
        if (query.isEmpty()) {
            result = applications.findVisible(companyId, jobId, status, onboardConfirmed, pageable);
            candidates = candidateNames(result.stream().map(Application::getUserId).distinct().toList());
        } else {
            var refs = applications.findVisibleApplicantRefs(companyId, jobId, status, onboardConfirmed, pageable.getSort());
            candidates = candidateNames(refs.stream().map(ApplicationRepository.ApplicantRef::getUserId).distinct().toList());
            var matches = refs.stream()
                .filter(ref -> normalizeSearch(candidates.get(ref.getUserId()).fullName()).contains(query))
                .map(ApplicationRepository.ApplicantRef::getId).toList();
            int from = (int) Math.min(pageable.getOffset(), matches.size());
            var pageIds = matches.subList(from, Math.min(from + size, matches.size()));
            var byId = applications.findAllById(pageIds).stream().collect(Collectors.toMap(Application::getId, Function.identity()));
            result = new PageImpl<>(pageIds.stream().map(byId::get).toList(), pageable, matches.size());
        }
        var confirmed = includeConfirmation ? employmentRecords.confirmedAtByApplication(result.getContent())
            : Map.<UUID, Instant>of();
        var summaries = result.getContent().stream().map(a -> {
            var candidate = candidates.get(a.getUserId());
            return new HrApplicationSummaryResponse(a.getId(), a.getJobId(), a.getJobTitle(), a.getCompanyId(),
                a.getCompanyName(), a.getUserId(), candidate.fullName(), a.getStatus(), a.getCreatedAt(), a.getUpdatedAt(),
                confirmed.get(a.getId()));
        }).toList();
        return PageResponse.of(result, summaries);
    }

    private Map<UUID, CandidateIdentity> candidateNames(List<UUID> ids) {
        var candidates = new HashMap<UUID, CandidateIdentity>();
        for (int from = 0; from < ids.size(); from += 100) {
            var batch = ids.subList(from, Math.min(from + 100, ids.size()));
            var names = identities.getBatch(batch);
            if (names == null || batch.stream().anyMatch(id -> names.get(id) == null))
                throw new RecruitmentDependencyException(502, "INVALID_CANDIDATE_IDENTITY", "Thông tin ứng viên không hợp lệ.");
            candidates.putAll(names);
        }
        return candidates;
    }

    private static String normalizeSearch(String value) {
        return value == null ? "" : java.text.Normalizer.normalize(value.trim().toLowerCase(java.util.Locale.ROOT)
            .replace('đ', 'd'), java.text.Normalizer.Form.NFD).replaceAll("\\p{M}+", "").replaceAll("\\s+", " ");
    }
}
