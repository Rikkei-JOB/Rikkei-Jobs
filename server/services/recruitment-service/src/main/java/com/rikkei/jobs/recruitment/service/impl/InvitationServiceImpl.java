package com.rikkei.jobs.recruitment.service.impl;

import com.rikkei.jobs.common.pagination.PageBounds;

import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.recruitment.config.InvitationException;
import com.rikkei.jobs.recruitment.config.InviteProperties;
import com.rikkei.jobs.recruitment.dto.request.CreateInvitationRequest;
import com.rikkei.jobs.recruitment.dto.request.InvitabilityRequest;
import com.rikkei.jobs.recruitment.dto.request.UpdateInvitationPrefsRequest;
import com.rikkei.jobs.recruitment.dto.response.InvitabilityResponse;
import com.rikkei.jobs.recruitment.dto.response.InvitationCreatedResponse;
import com.rikkei.jobs.recruitment.dto.response.InvitationFeedResponse;
import com.rikkei.jobs.recruitment.dto.response.InvitationItemResponse;
import com.rikkei.jobs.recruitment.dto.response.InvitationPrefsResponse;
import com.rikkei.jobs.recruitment.entity.InvitationBlock;
import com.rikkei.jobs.recruitment.entity.InvitationNotificationOutbox;
import com.rikkei.jobs.recruitment.entity.InvitationPrefLevel;
import com.rikkei.jobs.recruitment.entity.InvitationPrefs;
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
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class InvitationServiceImpl implements InvitationService {

    private static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");
    /** Trùng với enum cấp độ JD của company-service (DN-02). */
    private static final Set<String> JOB_LEVELS =
        Set.of("INTERN", "FRESHER", "JUNIOR", "MIDDLE", "SENIOR");

    private final JobInvitationRepository invitations;
    private final com.rikkei.jobs.recruitment.repository.ApplicationRepository applications;
    private final InvitationBlockRepository blocks;
    private final InvitationPrefsRepository prefs;
    private final InvitationPrefLevelRepository prefLevels;
    private final InvitationNotificationOutboxRepository outbox;
    private final CandidateNotificationService notifications;
    private final InvitationGate gate;
    private final InviteProperties properties;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    @Override
    @Transactional
    public InvitationCreatedResponse create(CreateInvitationRequest request) {
        Instant now = clock.instant();
        if (request.matchScore() < 0 || request.matchScore() > 100) {
            throw new BadRequestException("matchScore phải từ 0 đến 100.");
        }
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
            return new InvitabilityResponse(List.of(), false);
        }
        Set<UUID> invited = new HashSet<>(invitations.findInvitedUserIds(request.jobId(), userIds));
        // Hỏi một lần cho cả trang thay vì một lần cho mỗi ứng viên: 20 lượt gọi mạng tuần tự với timeout
        // 5 giây mỗi lượt có thể treo trang gần 100 giây.
        Set<UUID> applied = new HashSet<>(applications.findApplicantUserIds(request.jobId(), userIds));
        boolean quotaFull = invitations.countByJobIdAndStatus(request.jobId(), InvitationStatus.SENT)
            >= properties.getPerJobQuota();
        Instant now = clock.instant();
        // Số truy vấn cố định cho cả trang. Giữ nguyên thứ tự và quy tắc của InvitationGate.
        Map<UUID, JobInvitationRepository.UserSummary> summary = new HashMap<>();
        invitations.summarize(userIds, request.companyId(), InvitationStatus.SENT, today())
            .forEach(row -> summary.put(row.getUserId(), row));
        Set<UUID> blocked = new HashSet<>();
        blocks.findByCompanyIdAndUserIdIn(request.companyId(), userIds).forEach(b -> blocked.add(b.getUserId()));
        Map<UUID, Instant> pauses = new HashMap<>();
        prefs.findAllById(userIds).forEach(row -> pauses.put(row.getUserId(), row.getPausedUntil()));
        Map<UUID, Set<String>> levels = new HashMap<>();
        prefLevels.findByUserIdIn(userIds).forEach(row ->
            levels.computeIfAbsent(row.getUserId(), ignored -> new HashSet<>()).add(row.getLevel()));
        List<InvitabilityResponse.Item> items = userIds.stream().distinct().map(userId -> {
            boolean hasApplied = applied.contains(userId);
            if (hasApplied) {
                return new InvitabilityResponse.Item(userId, false, "ALREADY_APPLIED", true);
            }
            if (invited.contains(userId)) {
                return new InvitabilityResponse.Item(userId, false, "ALREADY_INVITED", false);
            }
            // Chỉ hỏi về phía ứng viên: điểm khớp, hạn mức JD và lời nhắn là việc của company-service.
            var counts = summary.get(userId);
            boolean accepting = gate.accepting(InvitationGate.Input.builder()
                .matchScore(0).jobPending(0).candidatePending(counts == null ? 0L : counts.getPending())
                .blocked(blocked.contains(userId))
                .pausedUntil(pauses.get(userId)).allowedLevels(levels.getOrDefault(userId, Set.of()))
                .jobLevel(request.jobLevel()).lastCompanyInviteAt(Optional.ofNullable(counts == null ? null : counts.getLastInvite()))
                .existing(Optional.empty()).message(null).now(now)
                .build());
            return new InvitabilityResponse.Item(userId, accepting, accepting ? null : "NOT_ACCEPTING", false);
        }).toList();
        return new InvitabilityResponse(items, quotaFull);
    }

    @Override
    @Transactional(readOnly = true)
    public InvitationFeedResponse listMine(UUID userId, String status, int page, int size) {
        if (page < 1 || size < 1 || size > 100) {
            throw new BadRequestException("page phải từ 1, size từ 1 đến 100.");
        }
        var pageable = PageRequest.of(PageBounds.index(page, size), size, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        Page<JobInvitation> found = status == null || status.isBlank()
            ? invitations.findByUserId(userId, pageable)
            : invitations.findByUserIdAndStatus(userId, parseStatus(status), pageable);
        LocalDate today = LocalDate.ofInstant(clock.instant(), VIETNAM);
        List<InvitationItemResponse> items = found.getContent().stream()
            .map(i -> toItem(i, today)).toList();
        return new InvitationFeedResponse(items, found.getTotalElements(), page, size,
            invitations.countByUserIdAndStatus(userId, InvitationStatus.SENT));
    }

    @Override
    @Transactional
    public void decline(UUID userId, UUID invitationId, boolean blockCompany) {
        // Lời mời của người khác trả 404 chứ không 403: không xác nhận giúp ai rằng id đó có tồn tại.
        JobInvitation invitation = invitations.findById(invitationId)
            .filter(i -> i.getUserId().equals(userId))
            .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy lời mời"));
        if (invitation.getStatus() != InvitationStatus.SENT) {
            throw new InvitationException(InviteErrorCode.INVITE_ALREADY_ANSWERED);
        }
        Instant now = clock.instant();
        invitation.setStatus(InvitationStatus.DECLINED);
        invitation.setRespondedAt(now);
        invitations.save(invitation);
        if (blockCompany && !blocks.existsByUserIdAndCompanyId(userId, invitation.getCompanyId())) {
            InvitationBlock block = new InvitationBlock();
            block.setUserId(userId);
            block.setCompanyId(invitation.getCompanyId());
            block.setCreatedAt(now);
            blocks.save(block);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public InvitationPrefsResponse prefs(UUID userId) {
        return new InvitationPrefsResponse(pausedUntil(userId), List.copyOf(allowedLevels(userId)),
            blockedCompanies(userId));
    }

    @Override
    @Transactional
    public InvitationPrefsResponse updatePrefs(UUID userId, UpdateInvitationPrefsRequest request) {
        Instant now = clock.instant();
        Instant pausedUntil = request.pausedUntil();
        // Quá khứ không phải lỗi, chỉ là đã hết tạm nghỉ. Nhưng quá 90 ngày thì đây là nút tắt hẳn trá hình.
        // Cộng một giờ dung sai: nút "90 ngày" của giao diện nằm đúng trên biên, máy người dùng chạy nhanh hơn
        // máy chủ vài giây là đủ để họ nhận 400 mà không có cách nào sửa.
        Instant latestPause = now.plus(properties.getMaxPauseDays(), ChronoUnit.DAYS).plus(1, ChronoUnit.HOURS);
        if (pausedUntil != null && pausedUntil.isAfter(latestPause)) {
            throw new BadRequestException(
                "Tạm nghỉ tối đa " + properties.getMaxPauseDays() + " ngày. Muốn dừng hẳn thì gỡ công khai hồ sơ.");
        }
        List<String> levels = request.levels() == null ? List.of() : request.levels();
        for (String level : levels) {
            if (!JOB_LEVELS.contains(level)) {
                throw new BadRequestException("Cấp độ không hợp lệ: " + level);
            }
        }

        InvitationPrefs row = prefs.findByUserId(userId).orElseGet(() -> {
            InvitationPrefs fresh = new InvitationPrefs();
            fresh.setUserId(userId);
            return fresh;
        });
        row.setPausedUntil(pausedUntil);
        row.setUpdatedAt(now);
        prefs.saveAndFlush(row);

        // Thay toàn bộ danh sách cấp độ, không cộng dồn: PUT là thay thế.
        prefLevels.deleteByUserId(userId);
        prefLevels.flush();
        for (String level : levels.stream().distinct().toList()) {
            InvitationPrefLevel entry = new InvitationPrefLevel();
            entry.setUserId(userId);
            entry.setLevel(level);
            prefLevels.save(entry);
        }
        return new InvitationPrefsResponse(pausedUntil, levels.stream().distinct().toList(),
            blockedCompanies(userId));
    }

    @Override
    @Transactional
    public void unblock(UUID userId, UUID companyId) {
        blocks.deleteByUserIdAndCompanyId(userId, companyId);
    }

    private InvitationItemResponse toItem(JobInvitation i, LocalDate today) {
        boolean expired = i.getJobDeadline() != null && i.getJobDeadline().isBefore(today);
        return new InvitationItemResponse(i.getId(), i.getJobId(), i.getJobTitle(), i.getCompanyName(),
            i.getJobLevel(), i.getJobDeadline(), i.getMessage(), i.getMatchScore(), i.getStatus().name(),
            expired, i.getCreatedAt(), i.getRespondedAt(),
            "/candidate/applications/new?jobId=" + i.getJobId());
    }

    /** Tên công ty lấy từ chính lời mời đã nhận, không gọi sang company-service. */
    private List<InvitationPrefsResponse.BlockedCompany> blockedCompanies(UUID userId) {
        var blocked = blocks.findByUserIdOrderByCreatedAtDesc(userId);
        if (blocked.isEmpty()) {
            return List.of();
        }
        var names = invitations.findByUserIdAndCompanyIdIn(userId,
                blocked.stream().map(InvitationBlock::getCompanyId).toList()).stream()
            .collect(java.util.stream.Collectors.toMap(JobInvitation::getCompanyId,
                JobInvitation::getCompanyName, (a, b) -> a));
        return blocked.stream()
            .map(b -> new InvitationPrefsResponse.BlockedCompany(b.getCompanyId(),
                names.getOrDefault(b.getCompanyId(), ""), b.getCreatedAt()))
            .toList();
    }

    private InvitationStatus parseStatus(String status) {
        try {
            return InvitationStatus.valueOf(status);
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Trạng thái không hợp lệ: " + status);
        }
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
    private static boolean isDuplicateInvitation(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof org.hibernate.exception.ConstraintViolationException violation
                && violation.getConstraintName() != null
                && violation.getConstraintName().toLowerCase(java.util.Locale.ROOT)
                    .contains("job_invitations_job_id_user_id_key")) {
                return true;
            }
        }
        return false;
    }

    private void lockJob(UUID jobId) {
        jdbc.queryForObject("select pg_advisory_xact_lock(hashtextextended(?,3003))", Object.class, jobId.toString());
    }

    private long pendingFor(UUID userId) {
        return invitations.countLivePending(userId, InvitationStatus.SENT, today());
    }

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), VIETNAM);
    }

    private Instant pausedUntil(UUID userId) {
        return prefs.findByUserId(userId).map(p -> p.getPausedUntil()).orElse(null);
    }

    private Set<String> allowedLevels(UUID userId) {
        return new LinkedHashSet<>(prefLevels.findByUserId(userId).stream().map(l -> l.getLevel()).toList());
    }

    /**
     * Lời mời gần nhất của cùng công ty mà ứng viên CHƯA trả lời, bất kể JD nào (spec 5.2).
     *
     * <p>Tính cả lời mời đã trả lời thì một ứng viên vừa hào hứng ứng tuyển sẽ bị báo là "không nhận lời mời"
     * suốt 30 ngày sau đó — đúng ngược với điều cần đạt.
     */
    private Optional<Instant> lastCompanyInvite(UUID companyId, UUID userId) {
        return invitations
            .findFirstByCompanyIdAndUserIdAndStatusOrderByCreatedAtDesc(companyId, userId, InvitationStatus.SENT)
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
            // Chỉ vi phạm khoá duy nhất mới là "đã có lời mời". Bắt mọi lỗi ràng buộc sẽ che mất bug sau này.
            if (isDuplicateInvitation(e)) {
                throw new InvitationException(InviteErrorCode.INVITE_DUPLICATE);
            }
            throw e;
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
