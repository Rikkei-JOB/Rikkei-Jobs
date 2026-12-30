package com.rikkei.jobs.recruitment.service;

import com.rikkei.jobs.common.config.exception.*;
import com.rikkei.jobs.common.config.security.principle.*;
import com.rikkei.jobs.recruitment.client.*;
import com.rikkei.jobs.recruitment.dto.request.*;
import com.rikkei.jobs.recruitment.dto.response.*;
import com.rikkei.jobs.recruitment.entity.*;
import com.rikkei.jobs.recruitment.repository.*;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service @RequiredArgsConstructor
public class InterviewSchedulingService {
    private final ApplicationRepository applications;
    private final InterviewRoundRepository rounds;
    private final InterviewSlotRepository slots;
    private final InterviewScheduleRepository schedules;
    private final InterviewResourceLock resources;
    private final IdentityCandidateClient identities;
    private final MeetRoomClient meet;
    private final InterviewNotifications notifications;
    private final CandidateNotificationService candidateNotifications;
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final InterviewLifecycleService lifecycle;
    private final SampleDeliveryPolicy delivery;

    record Context(Application application,InterviewRound round) {}
    Context locked(AuthPrincipal actor,UUID roundId,boolean hr) {
        if(actor==null || actor.getRole()!=(hr?Role.HR:Role.CANDIDATE)) throw new ForbiddenException("Không có quyền đặt lịch.");
        UUID appId=rounds.findApplicationIdByRoundId(roundId).orElseThrow(InterviewSchedulingService::missing);
        var app=applications.findForUpdate(appId).orElseThrow(InterviewSchedulingService::missing);
        if(hr ? !Objects.equals(app.getCompanyId(),actor.getCompanyId()) : !Objects.equals(app.getUserId(),actor.getUserId())) throw missing();
        var round=rounds.findForUpdate(roundId).orElseThrow(InterviewSchedulingService::missing);
        if(app.getStatus()!=ApplicationStatus.INTERVIEW || round.getResult()!=InterviewRoundResult.PENDING) throw new ConflictException("Vòng phỏng vấn không còn cho phép đặt lịch.");
        return new Context(app,round);
    }
    static ResourceNotFoundException missing(){return new ResourceNotFoundException("Không tìm thấy lịch phỏng vấn.");}
    void validate(List<InterviewSlotRequest> requests) {
        if(requests==null || requests.isEmpty() || requests.size()>5) throw new BadRequestException("Cần đề xuất từ 1 đến 5 khung giờ.");
        var sorted=new ArrayList<>(requests);
        for(var r:sorted) if(r==null || r.startAt()==null || r.endAt()==null || !r.startAt().toInstant().isAfter(clock.instant()) || Duration.between(r.startAt().toInstant(),r.endAt().toInstant()).compareTo(Duration.ofMinutes(30))<0)
            throw new BadRequestException("Khung giờ phải ở tương lai và dài ít nhất 30 phút.");
        sorted.sort(Comparator.comparing(r->r.startAt().toInstant()));
        for(int i=1;i<sorted.size();i++) if(sorted.get(i).startAt().toInstant().isBefore(sorted.get(i-1).endAt().toInstant())) throw new BadRequestException("Các khung giờ không được chồng lấn.");
    }
    @Transactional
    public InterviewProposalResponse propose(AuthPrincipal actor,UUID roundId,List<InterviewSlotRequest> requests) {
        validate(requests);var c=locked(actor,roundId,true);
        if(!slots.findByRoundIdOrderByStartAtAsc(roundId).isEmpty()) throw new ConflictException("Đã có đề xuất. Vui lòng dùng đổi lịch.");
        return createProposal(c,requests,actor.getUserId());
    }
    InterviewProposalResponse createProposal(Context c,List<InterviewSlotRequest> requests,UUID actorId) {
        validate(requests);UUID proposal=UUID.randomUUID();Instant now=clock.instant();
        var list=new ArrayList<InterviewSlotResponse>();
        for(var r:requests) {var s=new InterviewSlot();s.setId(UUID.randomUUID());s.setRoundId(c.round().getId());s.setProposalId(proposal);s.setStartAt(r.startAt().toInstant());s.setEndAt(r.endAt().toInstant());s.setStatus("OPEN");s.setCreatedAt(now);s.setCreatedBy(actorId);slots.save(s);list.add(slotResponse(s));}
        c.round().setSlotMutationId(proposal);rounds.save(c.round());
        var candidate=identities.get(c.application().getUserId());
        candidateNotifications.publish(c.application().getUserId(), c.application().getId(), "proposal:"+proposal,
            "INTERVIEW_INVITATION", "Bạn có lời mời phỏng vấn", c.round().getName()+" tại "+c.application().getCompanyName()+" — chọn khung giờ phù hợp.", "/candidate/interviews", now);
        notifications.enqueue("proposal:"+proposal,"INVITATION",new InterviewNotificationPayload(null,c.round().getId(),c.round().getName(),c.application().getCompanyName(),candidate.fullName(),candidate.email(),c.round().getInterviewerEmail(),null,null,null),List.of(candidate.email()),now);
        return new InterviewProposalResponse(proposal,c.round().getId(),list,proposal);
    }
    @Transactional
    public InterviewProposalResponse reschedule(AuthPrincipal actor,UUID roundId,List<InterviewSlotRequest> requests) {
        validate(requests);var c=locked(actor,roundId,true);
        if(schedules.findByRoundIdAndStatus(roundId,"SCHEDULED").isPresent())
            throw new ConflictException("Lịch đã xác nhận phải được đổi qua quản lý khung giờ, kèm lý do và xác nhận lịch hiện hành.");
        lifecycle.cancelRound(roundId,clock.instant());
        c.round().setScheduledAt(null);
        return createProposal(c,requests,actor.getUserId());
    }

    @Transactional
    public InterviewProposalResponse manage(AuthPrincipal actor,UUID roundId,ManageInterviewSlotsRequest request) {
        var c=locked(actor,roundId,true);
        if(request==null || request.mutationId()==null || request.slots()==null || request.slots().size()>5)
            throw new BadRequestException("Dữ liệu khung giờ không hợp lệ.");
        var all=slots.findByRoundIdOrderByStartAtAsc(roundId);
        var now=clock.instant();
        if(request.mutationId().equals(c.round().getSlotMutationId()))
            return new InterviewProposalResponse(request.mutationId(),roundId,all.stream().filter(s->"OPEN".equals(s.getStatus())).map(InterviewSchedulingService::slotResponse).toList(),request.mutationId());
        if(!Objects.equals(request.expectedMutationId(),c.round().getSlotMutationId()))
            throw new ConflictException("Khung giờ đã được HR khác thay đổi. Tải lại lịch trước khi lưu.");
        var booked=schedules.findByRoundIdAndStatus(roundId,"SCHEDULED").orElse(null);
        if(!Objects.equals(request.expectedScheduleId(),booked==null?null:booked.getId()))
            throw new ConflictException("Lịch đã được ứng viên hoặc HR khác thay đổi. Tải lại lịch trước khi lưu.");
        String reason=request.reason()==null?null:request.reason().strip();
        if(reason!=null && reason.length()>1000)throw new BadRequestException("Lý do đổi lịch tối đa 1.000 ký tự.");
        if(booked!=null) {
            var bookedSlot=slots.findById(booked.getSlotId()).orElseThrow(InterviewSchedulingService::missing);
            if(!bookedSlot.getStartAt().isAfter(now))throw new ConflictException("Không thể đổi lịch phỏng vấn đã bắt đầu.");
            if(reason==null || reason.isBlank())throw new BadRequestException("Nhập lý do đổi lịch đã xác nhận.");
            if(request.slots().isEmpty() || request.slots().stream().anyMatch(s->s==null || s.id()!=null))
                throw new BadRequestException("Đổi lịch cần từ 1 đến 5 khung giờ mới.");
            if(request.slots().size()==1 && request.slots().getFirst().startAt()!=null && request.slots().getFirst().endAt()!=null
                && request.slots().getFirst().startAt().toInstant().equals(bookedSlot.getStartAt()) && request.slots().getFirst().endAt().toInstant().equals(bookedSlot.getEndAt()))
                throw new BadRequestException("Lịch mới phải khác lịch đã xác nhận.");
        }
        var open=all.stream().filter(s->"OPEN".equals(s.getStatus()) && s.getStartAt().isAfter(now)).toList();
        if(request.slots().isEmpty() && !open.isEmpty() && !request.confirmEmpty())
            throw new BadRequestException("Xác nhận xoá hết khung giờ trước khi lưu.");
        if(!request.slots().isEmpty())validate(request.slots().stream().map(s->s==null?null:new InterviewSlotRequest(s.startAt(),s.endAt())).toList());
        var originals=new HashMap<UUID,InterviewSlot>();open.forEach(s->originals.put(s.getId(),s));
        var used=new HashSet<UUID>();
        for(var r:request.slots())if(r.id()!=null && (!used.add(r.id()) || !originals.containsKey(r.id())))
            throw new ConflictException("Khung giờ đã hết hạn, đã được chọn hoặc không thuộc đề xuất hiện tại.");
        if(booked!=null)lifecycle.cancelRound(roundId,now,actor.getUserId(),reason);
        boolean changed=booked!=null || open.size()!=request.slots().size();
        var result=new ArrayList<InterviewSlot>();
        var replacements=new HashMap<UUID,UUID>();
        for(var r:request.slots()) {
            var old=r.id()==null?null:originals.get(r.id());
            if(old!=null && old.getStartAt().equals(r.startAt().toInstant()) && old.getEndAt().equals(r.endAt().toInstant())){result.add(old);continue;}
            changed=true;
            var s=new InterviewSlot();s.setId(UUID.randomUUID());s.setRoundId(roundId);s.setProposalId(request.mutationId());
            s.setStartAt(r.startAt().toInstant());s.setEndAt(r.endAt().toInstant());s.setStatus("OPEN");s.setCreatedAt(now);s.setCreatedBy(actor.getUserId());
            slots.save(s);result.add(s);if(old!=null)replacements.put(old.getId(),s.getId());
        }
        if(changed) {
            slots.flush();
            if(booked==null)notifications.cancelPending(roundId);
            var retained=new HashSet<UUID>();result.forEach(s->retained.add(s.getId()));
            for(var old:open)if(!retained.contains(old.getId())) {
                old.setStatus("CANCELLED");old.setCancelledAt(now);old.setCancelledBy(actor.getUserId());
                old.setReplacedBy(replacements.get(old.getId()));old.setCancelReason(replacements.containsKey(old.getId())?"Sửa khung giờ":"Xoá khung giờ");slots.save(old);
            }
            var candidate=identities.get(c.application().getUserId());
            String event="proposal:"+roundId+":"+request.mutationId();
            boolean initial=all.isEmpty();
            candidateNotifications.publish(c.application().getUserId(),c.application().getId(),event,"INTERVIEW_INVITATION",
                initial?"Bạn có lời mời phỏng vấn":"Khung giờ phỏng vấn đã được cập nhật",
                result.isEmpty()?"Nhà tuyển dụng đã thu hồi các khung giờ. Vui lòng chờ đề xuất mới.":c.round().getName()+" — chọn một khung giờ phù hợp.","/candidate/interviews",now);
            notifications.enqueue(event,initial?"INVITATION":"PROPOSAL_UPDATED",new InterviewNotificationPayload(null,roundId,c.round().getName(),c.application().getCompanyName(),candidate.fullName(),candidate.email(),c.round().getInterviewerEmail(),null,null,null),List.of(candidate.email()),now);
        }
        c.round().setSlotMutationId(request.mutationId());rounds.save(c.round());
        return new InterviewProposalResponse(request.mutationId(),roundId,result.stream().map(InterviewSchedulingService::slotResponse).toList(),request.mutationId());
    }
    @Transactional
    public InterviewScheduleResponse pick(AuthPrincipal actor,UUID roundId,UUID slotId) {
        var c=locked(actor,roundId,false);
        resources.lock(c.application().getUserId(),c.round().getInterviewerEmail());
        var slot=slots.findById(slotId).filter(s->s.getRoundId().equals(roundId)).orElseThrow(InterviewSchedulingService::missing);
        var existing=schedules.findByRoundIdAndStatus(roundId,"SCHEDULED");
        if(existing.isPresent() && existing.get().getSlotId().equals(slotId)) return scheduleResponse(existing.get(),slot);
        if(!"OPEN".equals(slot.getStatus()) || !slot.getStartAt().isAfter(clock.instant()) || existing.isPresent()) throw new ConflictException("Khung giờ không còn khả dụng.");
        boolean conflict=Boolean.TRUE.equals(jdbc.queryForObject("""
            select exists(select 1 from recruitment.interview_schedules s join recruitment.interview_slots t on t.id=s.slot_id
            where s.status='SCHEDULED' and (s.candidate_id=? or lower(s.interviewer_email)=?) and t.start_at<? and t.end_at>?)
            """,Boolean.class,c.application().getUserId(),InterviewResourceLock.email(c.round().getInterviewerEmail()),Timestamp.from(slot.getEndAt()),Timestamp.from(slot.getStartAt())));
        if(conflict) throw new ConflictException("Ứng viên hoặc người phỏng vấn đã có lịch trong khung giờ này.");
        var candidate=identities.get(c.application().getUserId());
        delivery.checkMeet(meet, c.application(), roundId, slot.getCreatedBy(), candidate.email(),
                c.round().getInterviewerEmail());
        String url=meet.create(c.application().getCompanyId(),slotId,c.round().getName(),slot.getStartAt(),slot.getEndAt());
        if(!slot.getStartAt().isAfter(clock.instant())) throw new ConflictException("Khung giờ đã bắt đầu.");
        var s=new InterviewSchedule();s.setId(UUID.randomUUID());s.setRoundId(roundId);s.setSlotId(slotId);s.setMeetUrl(url);s.setStatus("SCHEDULED");s.setCandidateId(c.application().getUserId());s.setCandidateEmail(InterviewResourceLock.email(candidate.email()));s.setInterviewerEmail(InterviewResourceLock.email(c.round().getInterviewerEmail()));s.setCreatedAt(clock.instant());s.setReminder1hSuppressed(!slot.getStartAt().isAfter(clock.instant().plusSeconds(3600)));schedules.saveAndFlush(s);
        for(var other:slots.findByRoundIdOrderByStartAtAsc(roundId)) {if("OPEN".equals(other.getStatus())) {other.setStatus(other.getId().equals(slotId)?"PICKED":"CANCELLED");slots.save(other);}}
        c.round().setScheduledAt(slot.getStartAt());rounds.save(c.round());
        candidateNotifications.publish(c.application().getUserId(), c.application().getId(), "schedule:"+s.getId()+":confirmed",
            "INTERVIEW_CONFIRMED", "Lịch phỏng vấn đã được xác nhận", c.round().getName()+" tại "+c.application().getCompanyName()+" — xem thời gian và phòng phỏng vấn.", "/candidate/interviews", clock.instant());
        notifications.cancelPending(roundId);
        notifications.enqueue("schedule:"+s.getId(),"CONFIRMATION",new InterviewNotificationPayload(s.getId(),roundId,c.round().getName(),c.application().getCompanyName(),candidate.fullName(),candidate.email(),s.getInterviewerEmail(),slot.getStartAt(),slot.getEndAt(),url),List.of(s.getCandidateEmail(),s.getInterviewerEmail()),clock.instant());
        return scheduleResponse(s,slot);
    }
    public static InterviewSlotResponse slotResponse(InterviewSlot s){return new InterviewSlotResponse(s.getId(),s.getRoundId(),s.getProposalId(),s.getStartAt(),s.getEndAt(),s.getStatus(),s.getCreatedBy(),s.getCancelledAt(),s.getCancelledBy(),s.getCancelReason(),s.getReplacedBy());}
    public static InterviewScheduleResponse scheduleResponse(InterviewSchedule s,InterviewSlot t){return new InterviewScheduleResponse(s.getId(),s.getRoundId(),s.getSlotId(),t.getStartAt(),t.getEndAt(),s.getMeetUrl(),s.getStatus(),s.getCancelledAt(),s.getCancelledBy(),s.getCancelReason());}
}
