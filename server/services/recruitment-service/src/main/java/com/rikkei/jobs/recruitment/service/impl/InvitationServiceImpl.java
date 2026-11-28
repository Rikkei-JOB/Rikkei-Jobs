package com.rikkei.jobs.recruitment.service.impl;

import com.rikkei.jobs.recruitment.config.InvitationException;
import com.rikkei.jobs.recruitment.dto.request.CreateInvitationRequest;
import com.rikkei.jobs.recruitment.dto.request.InvitabilityRequest;
import com.rikkei.jobs.recruitment.dto.response.InvitabilityResponse;
import com.rikkei.jobs.recruitment.dto.response.InvitationCreatedResponse;
import com.rikkei.jobs.recruitment.entity.InvitationNotificationOutbox;
import com.rikkei.jobs.recruitment.entity.InvitationStatus;
import com.rikkei.jobs.recruitment.entity.JobInvitation;
import com.rikkei.jobs.recruitment.exception.InviteErrorCode;
import com.rikkei.jobs.recruitment.repository.InvitationBlockRepository;
import com.rikkei.jobs.recruitment.repository.InvitationNotificationOutboxRepository;
import com.rikkei.jobs.recruitment.repository.InvitationPrefLevelRepository;
import com.rikkei.jobs.recruitment.repository.InvitationPrefsRepository;
import com.rikkei.jobs.recruitment.repository.JobInvitationRepository;
import com.rikkei.jobs.recruitment.service.CandidateNotificationService;
import com.rikkei.jobs.recruitment.service.InvitationGate;
import com.rikkei.jobs.recruitment.service.InvitationService;
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class InvitationServiceImpl implements InvitationService {

    private final JobInvitationRepository invitations;
    private final InvitationBlockRepository blocks;
    private final InvitationPrefsRepository prefs;
    private final InvitationPrefLevelRepository prefLevels;
    private final InvitationNotificationOutboxRepository outbox;
    private final CandidateNotificationService notifications;
    private final InvitationGate gate;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    @Override
    @Transactional
    public InvitationCreatedResponse create(CreateInvitationRequest request) {
        Instant now = clock.instant();
        // Khoá theo JD trước khi đếm hạn mức: hai HR bấm cùng lúc không được cùng vượt qua ngưỡng 30.
        lockJob(request.jobId());

        InvitationGate.Decision decision = gate.check(inputFor(request, now));
        if (decision != InvitationGate.Decision.OK) {
            throw new InvitationException(switch (decision) {
                case DUPLICATE -> InviteErrorCode.INVITE_DUPLICATE;
                case MESSAGE_LENGTH -> InviteErrorCode.INVITE_MESSAGE_LENGTH;
                case LOW_MATCH -> InviteErrorCode.INVITE_LOW_MATCH;
                case QUOTA_FULL -> InviteErrorCode.INVITE_QUOTA_FULL;
                default -> InviteErrorCode.INVITE_NOT_ACCEPTING;
            });
        }

        JobInvitation invitation = save(request, now);
        notifications.publishInvitation(request.userId(), invitation.getId(),
            "invitation:" + invitation.getId(), "Bạn có lời mời ứng tuyển",
            request.companyName() + " mời bạn ứng tuyển " + request.jobTitle() + ": " + request.message(),
            "/candidate/invitations", now);
        queueEmail(invitation, now);
        return new InvitationCreatedResponse(invitation.getId(), invitation.getStatus().name());
    }

    @Override
    @Transactional(readOnly = true)
    public InvitabilityResponse invitability(InvitabilityRequest request) {
        List<UUID> userIds = request.userIds() == null ? List.of() : request.userIds();
        if (userIds.isEmpty()) {
            return new InvitabilityResponse(List.of());
        }
        Set<UUID> invited = new HashSet<>(invitations.findInvitedUserIds(request.jobId(), userIds));
        Instant now = clock.instant();
        List<InvitabilityResponse.Item> items = userIds.stream().distinct().map(userId -> {
            if (invited.contains(userId)) {
                return new InvitabilityResponse.Item(userId, false, "ALREADY_INVITED");
            }
            // Chỉ hỏi về phía ứng viên: điểm khớp, hạn mức JD và lời nhắn là việc của company-service.
            boolean accepting = gate.accepting(InvitationGate.Input.builder()
                .matchScore(0).jobPending(0).candidatePending(pendingFor(userId))
                .blocked(blocks.existsByUserIdAndCompanyId(userId, request.companyId()))
                .pausedUntil(pausedUntil(userId)).allowedLevels(allowedLevels(userId))
                .jobLevel(request.jobLevel()).lastCompanyInviteAt(lastCompanyInvite(request.companyId(), userId))
                .existing(Optional.empty()).message(null).now(now)
                .build());
            return new InvitabilityResponse.Item(userId, accepting, accepting ? null : "NOT_ACCEPTING");
        }).toList();
        return new InvitabilityResponse(items);
    }

    private InvitationGate.Input inputFor(CreateInvitationRequest request, Instant now) {
        return InvitationGate.Input.builder()
            .matchScore(request.matchScore())
            .jobPending(invitations.countByJobIdAndStatus(request.jobId(), InvitationStatus.SENT))
            .candidatePending(pendingFor(request.userId()))
            .blocked(blocks.existsByUserIdAndCompanyId(request.userId(), request.companyId()))
            .pausedUntil(pausedUntil(request.userId()))
            .allowedLevels(allowedLevels(request.userId()))
            .jobLevel(request.jobLevel())
            .lastCompanyInviteAt(lastCompanyInvite(request.companyId(), request.userId()))
            .existing(invitations.findByJobIdAndUserId(request.jobId(), request.userId())
                .map(JobInvitation::getStatus))
            .message(request.message())
            .now(now)
            .build();
    }

    /**
     * Khoá tư vấn theo jobId trong transaction. Không khoá hàng JD vì JD thuộc company-service;
     * khoá này chỉ cần đủ để hai lần đếm hạn mức không chạy chồng nhau.
     */
    private void lockJob(UUID jobId) {
        jdbc.queryForObject("select pg_advisory_xact_lock(hashtextextended(?,3003))", Object.class, jobId.toString());
    }

    private long pendingFor(UUID userId) {
        return invitations.countByUserIdAndStatus(userId, InvitationStatus.SENT);
    }

    private Instant pausedUntil(UUID userId) {
        return prefs.findByUserId(userId).map(p -> p.getPausedUntil()).orElse(null);
    }

    private Set<String> allowedLevels(UUID userId) {
        return new LinkedHashSet<>(prefLevels.findByUserId(userId).stream().map(l -> l.getLevel()).toList());
    }

    /** Lời mời gần nhất của cùng công ty, bất kể JD nào: dùng cho khoảng nguội 30 ngày. */
    private Optional<Instant> lastCompanyInvite(UUID companyId, UUID userId) {
        return invitations.findFirstByCompanyIdAndUserIdOrderByCreatedAtDesc(companyId, userId)
            .map(JobInvitation::getCreatedAt);
    }

    private JobInvitation save(CreateInvitationRequest request, Instant now) {
        JobInvitation invitation = new JobInvitation();
        invitation.setId(UUID.randomUUID());
        invitation.setJobId(request.jobId());
        invitation.setUserId(request.userId());
        invitation.setCompanyId(request.companyId());
        invitation.setCompanyName(request.companyName());
        invitation.setJobTitle(request.jobTitle());
        invitation.setJobLevel(request.jobLevel());
        invitation.setJobDeadline(request.jobDeadline());
        invitation.setMessage(request.message());
        invitation.setMatchScore(request.matchScore());
        invitation.setStatus(InvitationStatus.SENT);
        invitation.setInvitedBy(request.invitedBy());
        invitation.setCreatedAt(now);
        try {
            // Khoá duy nhất (job_id, user_id) là chốt chặn cuối cùng nếu hai request lọt qua cùng lúc.
            return invitations.saveAndFlush(invitation);
        } catch (DataIntegrityViolationException e) {
            throw new InvitationException(InviteErrorCode.INVITE_DUPLICATE);
        }
    }

    private void queueEmail(JobInvitation invitation, Instant now) {
        InvitationNotificationOutbox row = new InvitationNotificationOutbox();
        row.setId(UUID.randomUUID());
        row.setInvitationId(invitation.getId());
        row.setUserId(invitation.getUserId());
        row.setStatus("PENDING");
        row.setAttempts(0);
        row.setNextAttemptAt(now);
        row.setCreatedAt(now);
        outbox.save(row);
    }
}
