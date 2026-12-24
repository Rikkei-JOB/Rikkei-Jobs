package com.rikkei.jobs.recruitment.service;

import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.common.config.exception.ConflictException;
import com.rikkei.jobs.common.config.exception.ForbiddenException;
import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.recruitment.dto.request.CreateOfferRequest;
import com.rikkei.jobs.recruitment.dto.response.OfferResponse;
import com.rikkei.jobs.recruitment.dto.response.EmploymentRecordResponse;
import com.rikkei.jobs.recruitment.entity.ApplicationStatus;
import com.rikkei.jobs.recruitment.entity.EmploymentRecord;
import com.rikkei.jobs.recruitment.entity.Offer;
import com.rikkei.jobs.recruitment.entity.OfferStatus;
import com.rikkei.jobs.recruitment.repository.ApplicationRepository;
import com.rikkei.jobs.recruitment.repository.EmploymentRecordRepository;
import com.rikkei.jobs.recruitment.repository.InterviewRoundRepository;
import com.rikkei.jobs.recruitment.repository.OfferRepository;
import java.time.Clock;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service @RequiredArgsConstructor
public class OfferCommandService {
    private final ApplicationRepository applications;
    private final OfferRepository offers;
    private final EmploymentRecordRepository employmentRecords;
    private final InterviewRoundRepository rounds;
    private final OfferEligibilityPolicy eligibility;
    private final OfferLocationService locations;
    private final ApplicationTransitionService transitions;
    private final Clock clock;
    private final InterviewQueryService interviewQueries;
    private final CandidateNotificationService candidateNotifications;
    private final com.rikkei.jobs.recruitment.repository.ApplicationStatusHistoryRepository histories;
    private static final java.time.ZoneId VIETNAM = java.time.ZoneId.of("Asia/Ho_Chi_Minh");

    @Transactional
    public OfferResponse send(AuthPrincipal actor, UUID applicationId, CreateOfferRequest request) {
        if (actor == null || actor.getRole() != Role.HR) throw new ForbiddenException("Chỉ HR được gửi offer.");
        var application = applications.findForUpdate(applicationId)
            .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đơn ứng tuyển."));
        if (!application.getCompanyId().equals(actor.getCompanyId()))
            throw new ResourceNotFoundException("Không tìm thấy đơn ứng tuyển.");
        var previous = offers.findByApplicationId(applicationId).orElse(null);
        if (application.getStatus() != ApplicationStatus.INTERVIEW || (previous != null && previous.getStatus() != OfferStatus.REVOKED))
            throw new ConflictException("Đơn không ở trạng thái cho phép gửi offer.");
        var interviewRounds = rounds.findByApplicationIdOrderByRoundNoAsc(applicationId);
        eligibility.requireEligible(interviewRounds);
        var schedules = interviewQueries.scheduleMap(interviewRounds.stream().map(com.rikkei.jobs.recruitment.entity.InterviewRound::getId).toList());
        for (var round : interviewRounds) {
            var schedule = schedules.get(round.getId());
            if (schedule == null || !("SCHEDULED".equals(schedule.status()) || "DONE".equals(schedule.status())) || clock.instant().isBefore(schedule.endAt()))
                throw new ConflictException("Mọi vòng phải có lịch xác nhận đã kết thúc và không bị huỷ trước khi gửi offer.");
        }
        if (request == null || request.position() == null || request.position().isBlank()
            || request.salary() == null || request.salary().signum() <= 0 || request.salary().stripTrailingZeros().scale() > 0
            || request.salary().precision() > 18 || request.startDate() == null || request.branchId() == null
            || request.responseDeadline() == null || !request.responseDeadline().toInstant().isAfter(clock.instant()))
            throw new BadRequestException("Thông tin offer không hợp lệ.");
        if (request.startDate().isBefore(clock.instant().atZone(VIETNAM).toLocalDate()))
            throw new BadRequestException("Ngày bắt đầu không được ở quá khứ theo giờ Việt Nam.");
        if (!request.responseDeadline().toInstant().isBefore(request.startDate().atStartOfDay(VIETNAM).toInstant()))
            throw new BadRequestException("Hạn trả lời phải trước ngày bắt đầu làm việc theo giờ Việt Nam.");
        String location = locations.resolve(application.getJobId(), application.getCompanyId(), request.branchId());
        var offer = new Offer();
        offer.setId(UUID.randomUUID()); offer.setApplicationId(applicationId);
        offer.setVersion(previous == null ? 1 : previous.getVersion() + 1);
        offer.setPosition(request.position().strip()); offer.setSalary(request.salary().longValueExact());
        offer.setStartDate(request.startDate()); offer.setWorkLocation(location);
        offer.setNote(request.note() == null ? null : request.note().strip());
        offer.setResponseDeadline(request.responseDeadline().toInstant());
        offer.setStatus(OfferStatus.SENT); offer.setCreatedAt(clock.instant());
        offers.saveAndFlush(offer);
        transitions.transition(applicationId, ApplicationStatus.OFFER, actor.getUserId(), null);
        offer.setSentHistoryId(histories.findByApplicationIdOrderByCreatedAtAscIdAsc(applicationId).getLast().getId());
        offers.saveAndFlush(offer);
        return OfferResponse.from(offer);
    }

    @Transactional
    public OfferResponse revoke(AuthPrincipal actor, UUID applicationId, com.rikkei.jobs.recruitment.dto.request.RevokeOfferRequest request) {
        if (actor == null || actor.getRole() != Role.HR) throw new ForbiddenException("Chỉ HR được thu hồi offer.");
        var application = applications.findForUpdate(applicationId).orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đơn ứng tuyển."));
        if (!application.getCompanyId().equals(actor.getCompanyId())) throw new ResourceNotFoundException("Không tìm thấy đơn ứng tuyển.");
        if (request == null || request.offerId() == null || request.reason() == null || request.reason().isBlank() || request.reason().strip().length() > 1000)
            throw new BadRequestException("Nhập offer và lý do thu hồi từ 1 đến 1.000 ký tự.");
        var offer = offers.findByApplicationIdForUpdate(applicationId).orElseThrow(() -> new ConflictException("Chưa có offer để thu hồi."));
        if (!offer.getId().equals(request.offerId()) || application.getStatus() != ApplicationStatus.OFFER)
            throw new ConflictException("Offer không còn là bản đang chờ phản hồi.");
        requireOpen(offer);
        offer.setStatus(OfferStatus.REVOKED); offer.setRevokedAt(clock.instant());
        offer.setRevokedBy(actor.getUserId()); offer.setRevokeReason(request.reason().strip());
        offers.saveAndFlush(offer);
        transitions.transition(applicationId, ApplicationStatus.INTERVIEW, actor.getUserId(), request.reason().strip());
        return OfferResponse.from(offer);
    }

    @Transactional
    public OfferResponse accept(AuthPrincipal actor, UUID offerId) {
        var locked = lockOwned(actor, offerId);
        requireOpen(locked.offer());
        locked.offer().setStatus(OfferStatus.ACCEPTED);
        locked.offer().setRespondedAt(clock.instant());
        offers.saveAndFlush(locked.offer());
        transitions.transition(locked.application().getId(), ApplicationStatus.HIRED, actor.getUserId(), null);
        var record = new EmploymentRecord();
        record.setId(UUID.randomUUID()); record.setApplicationId(locked.application().getId());
        record.setUserId(locked.application().getUserId()); record.setCompanyId(locked.application().getCompanyId());
        record.setJobId(locked.application().getJobId()); record.setPosition(locked.offer().getPosition());
        record.setStartDate(locked.offer().getStartDate());
        employmentRecords.saveAndFlush(record);
        return OfferResponse.from(locked.offer());
    }

    @Transactional
    public OfferResponse decline(AuthPrincipal actor, UUID offerId, String reason) {
        var locked = lockOwned(actor, offerId);
        requireOpen(locked.offer());
        String cleaned = reason == null ? null : reason.strip();
        if (cleaned == null || cleaned.isBlank() || cleaned.length() > 1000)
            throw new BadRequestException("Lý do từ chối phải từ 1 đến 1.000 ký tự.");
        locked.offer().setStatus(OfferStatus.DECLINED);
        locked.offer().setRespondedAt(clock.instant());
        locked.offer().setDeclineReason(cleaned);
        offers.saveAndFlush(locked.offer());
        transitions.transition(locked.application().getId(), ApplicationStatus.REJECTED, actor.getUserId(), null);
        return OfferResponse.from(locked.offer());
    }

    @Transactional
    public EmploymentRecordResponse confirmOnboard(AuthPrincipal actor, UUID applicationId) {
        if (actor == null || actor.getRole() != Role.HR) throw new ForbiddenException("Chỉ HR được xác nhận đi làm.");
        var application = applications.findForUpdate(applicationId)
            .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đơn ứng tuyển."));
        if (!application.getCompanyId().equals(actor.getCompanyId()))
            throw new ResourceNotFoundException("Không tìm thấy đơn ứng tuyển.");
        var offer = offers.findByApplicationIdForUpdate(applicationId)
            .orElseThrow(() -> new ConflictException("Đơn chưa có offer được chấp nhận."));
        if (offer.getStatus() != OfferStatus.ACCEPTED || application.getStatus() != ApplicationStatus.HIRED)
            throw new ConflictException("Chưa thể xác nhận ứng viên đi làm.");
        var record = employmentRecords.findByApplicationId(applicationId)
            .orElseThrow(() -> new ConflictException("Chưa có bản ghi việc làm."));
        if (record.getConfirmedAt() == null) {
            var confirmedAt = clock.instant();
            if (confirmedAt.atZone(VIETNAM).toLocalDate().isBefore(offer.getStartDate()))
                throw new ConflictException("Chỉ có thể xác nhận đi làm từ ngày bắt đầu theo giờ Việt Nam.");
            record.setConfirmedAt(confirmedAt);
            employmentRecords.saveAndFlush(record);
            candidateNotifications.onboardingConfirmed(application, confirmedAt);
        }
        return EmploymentRecordResponse.from(record, application.getCompanyName());
    }

    private record Locked(com.rikkei.jobs.recruitment.entity.Application application, Offer offer) {}

    private Locked lockOwned(AuthPrincipal actor, UUID offerId) {
        if (actor == null || actor.getRole() != Role.CANDIDATE)
            throw new ForbiddenException("Chỉ ứng viên được phản hồi offer.");
        var visible = offers.findById(offerId)
            .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy offer."));
        var application = applications.findForUpdate(visible.getApplicationId())
            .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy offer."));
        if (!application.getUserId().equals(actor.getUserId()))
            throw new ResourceNotFoundException("Không tìm thấy offer.");
        var offer = offers.findByApplicationIdForUpdate(application.getId())
            .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy offer."));
        if (!offer.getId().equals(offerId)) throw new ConflictException("Offer này đã được thay thế; vui lòng xem bản mới nhất.");
        return new Locked(application, offer);
    }

    private void requireOpen(Offer offer) {
        if (offer.getStatus() != OfferStatus.SENT || !clock.instant().isBefore(offer.getResponseDeadline()))
            throw new ConflictException("Offer không còn hiệu lực để phản hồi.");
    }
}
