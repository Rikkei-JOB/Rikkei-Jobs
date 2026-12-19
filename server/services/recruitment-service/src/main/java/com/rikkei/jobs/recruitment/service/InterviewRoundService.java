package com.rikkei.jobs.recruitment.service;

import com.rikkei.jobs.common.config.exception.*;
import com.rikkei.jobs.common.config.security.principle.*;
import com.rikkei.jobs.recruitment.dto.request.*;
import com.rikkei.jobs.recruitment.dto.response.InterviewRoundResponse;
import com.rikkei.jobs.recruitment.client.CompanyInterviewerClient;
import com.rikkei.jobs.recruitment.config.RecruitmentDependencyException;
import com.rikkei.jobs.common.util.HtmlSanitizer;
import com.rikkei.jobs.common.util.RichTextRules;
import com.rikkei.jobs.recruitment.entity.*;
import com.rikkei.jobs.recruitment.repository.*;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service @RequiredArgsConstructor
public class InterviewRoundService {
    private final ApplicationRepository applications;
    private final InterviewRoundRepository rounds;
    private final InterviewRoundRevisionRepository revisions;
    private final Clock clock;
    private final CompanyInterviewerClient interviewers;
    private final InterviewLifecycleService interviewLifecycle;
    private final InterviewQueryService interviewQueries;

    @Transactional
    public InterviewRoundResponse create(AuthPrincipal actor, UUID applicationId, CreateRoundRequest request) {
        requireEditable(actor, applicationId);
        if (request == null || request.name() == null || request.name().isBlank() || request.interviewerId() == null) {
            throw new BadRequestException("Thông tin vòng phỏng vấn không hợp lệ.");
        }
        UUID roundId = request.roundId() == null ? UUID.randomUUID() : request.roundId();
        if (request.roundId() != null) {
            var existing = rounds.findById(roundId);
            if (existing.isPresent()) {
                var round = existing.get();
                if (!applicationId.equals(round.getApplicationId())) {
                    throw new ConflictException("Không thể dùng lại mã vòng phỏng vấn này.");
                }
                return toResponse(round);
            }
        }
        var interviewer = interviewers.resolve(actor.getCompanyId(), request.interviewerId());
        if (interviewer == null || !request.interviewerId().equals(interviewer.id())
                || interviewer.email() == null || interviewer.email().isBlank() || interviewer.email().strip().length() > 320) {
            throw new RecruitmentDependencyException(502, "INVALID_DEPENDENCY_RESPONSE", "Thông tin HR từ dịch vụ công ty không hợp lệ.");
        }
        var round = new InterviewRound();
        round.setId(roundId);
        round.setApplicationId(applicationId);
        round.setRoundNo(rounds.maxRoundNo(applicationId) + 1);
        round.setName(request.name().strip());
        round.setInterviewerEmail(interviewer.email().strip());
        round.setScheduledAt(request.scheduledAt());
        round.setResult(InterviewRoundResult.PENDING);
        round.setCreatedAt(clock.instant());
        return toResponse(rounds.saveAndFlush(round));
    }

    @Transactional
    public InterviewRoundResponse update(AuthPrincipal actor, UUID applicationId, UUID roundId, UpdateRoundRequest request) {
        requireEditable(actor, applicationId);
        var round = rounds.findByIdAndApplicationId(roundId, applicationId)
            .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy vòng phỏng vấn."));
        return saveResult(actor, round, request);
    }

    private InterviewRoundResponse saveResult(AuthPrincipal actor, InterviewRound round, UpdateRoundRequest request) {
        UUID applicationId = round.getApplicationId();
        UUID roundId = round.getId();
        if (request == null || request.result() == null) throw new BadRequestException("Kết quả vòng phỏng vấn không hợp lệ.");
        BigDecimal score = round.getScore();
        String rawNote = request.note();
        // Chặn chuỗi khổng lồ trước khi lọc HTML.
        if (rawNote != null && rawNote.length() > RichTextRules.MAX_RAW_LENGTH)
            throw new BadRequestException("Ghi chú vòng phỏng vấn quá dài.");
        String note = rawNote == null ? null : HtmlSanitizer.sanitize(rawNote.strip());
        // Bộ lọc đổi &nbsp; thành ký tự U+00A0 mà strip() không coi là khoảng trắng, nên bỏ riêng ở đây.
        if (note != null && RichTextRules.toPlainText(note).replace(' ', ' ').isBlank()) note = null;
        if (note != null && RichTextRules.plainTextLength(note) > 2000)
            throw new BadRequestException("Ghi chú vòng phỏng vấn quá dài.");
        String reason = request.reason() == null ? null : request.reason().strip();
        if (reason != null && reason.length() > 1000) throw new BadRequestException("Lý do chỉnh sửa tối đa 1.000 ký tự.");
        boolean changed = round.getResult() != request.result() || !Objects.equals(round.getNote(), note);
        if (changed && round.getResult() != InterviewRoundResult.PENDING && (reason == null || reason.isBlank()))
            throw new BadRequestException("Nhập lý do khi sửa đánh giá hoặc đặt lại Chờ kết quả.");
        if (request.result() == InterviewRoundResult.NO_SHOW && (note == null || note.isBlank()))
            throw new BadRequestException("Nhập nhận xét khi ghi nhận ứng viên không tham dự.");
        if (request.result() != InterviewRoundResult.PENDING) {
            var schedule = interviewQueries.scheduleMap(List.of(roundId)).get(roundId);
            if (schedule == null || !("SCHEDULED".equals(schedule.status()) || "DONE".equals(schedule.status())))
                throw new ConflictException("Cần có lịch phỏng vấn đã xác nhận và không bị huỷ để cập nhật kết quả.");
            if (clock.instant().isBefore(schedule.endAt()))
                throw new ConflictException("Chỉ có thể cập nhật kết quả sau giờ kết thúc phỏng vấn.");
        }
        if (changed) {
            var revision = new InterviewRoundRevision();
            revision.setId(UUID.randomUUID()); revision.setRoundId(roundId); revision.setApplicationId(applicationId);
            revision.setActorId(actor.getUserId()); revision.setCreatedAt(clock.instant());
            revision.setOldResult(round.getResult()); revision.setNewResult(request.result());
            revision.setOldScore(round.getScore()); revision.setNewScore(score);
            revision.setOldNote(round.getNote()); revision.setNewNote(note);
            revision.setReason(reason);
            revisions.save(revision);
            round.setResult(request.result()); round.setNote(note);
        }
        if (request.result() != InterviewRoundResult.PENDING) interviewLifecycle.completeForRound(roundId, clock.instant());
        return toResponse(rounds.saveAndFlush(round));
    }

    @Transactional(readOnly = true)
    public List<InterviewRoundResponse> list(UUID applicationId) {
        return rounds.findByApplicationIdOrderByRoundNoAsc(applicationId).stream().map(this::toResponse).toList();
    }

    private void requireEditable(AuthPrincipal actor, UUID applicationId) {
        if (actor == null || actor.getRole() != Role.HR) throw new ForbiddenException("Chỉ HR được sửa vòng phỏng vấn.");
        var application = applications.findForUpdate(applicationId)
            .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đơn ứng tuyển."));
        if (!application.getCompanyId().equals(actor.getCompanyId()))
            throw new ResourceNotFoundException("Không tìm thấy đơn ứng tuyển.");
        if (application.getStatus() != ApplicationStatus.INTERVIEW)
            throw new ConflictException("Chỉ có thể sửa vòng khi đơn đang phỏng vấn.");
    }

    private InterviewRoundResponse toResponse(InterviewRound round) {
        return new InterviewRoundResponse(round.getId(), round.getApplicationId(), round.getRoundNo(),
            round.getName(), round.getInterviewerEmail(), round.getScheduledAt(), round.getResult(),
            round.getScore(), round.getNote(), round.getCreatedAt(),List.of(),null,round.getSlotMutationId());
    }
}
