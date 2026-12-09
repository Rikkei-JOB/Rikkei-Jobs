package com.rikkei.jobs.ai.service;

import com.rikkei.jobs.ai.client.CompanyMatchClient;
import com.rikkei.jobs.ai.client.ProfileCvClient;
import com.rikkei.jobs.ai.client.ProfileCvClient.Cv;
import com.rikkei.jobs.ai.dto.request.AiWriteRequest;
import com.rikkei.jobs.ai.dto.response.AiDraftResponse;
import com.rikkei.jobs.ai.entity.AiDraft;
import com.rikkei.jobs.ai.entity.AiDraft.InputSnapshot;
import com.rikkei.jobs.ai.entity.AiDraft.Section;
import com.rikkei.jobs.ai.entity.AiDraft.Status;
import com.rikkei.jobs.ai.entity.AiFeature;
import com.rikkei.jobs.ai.repository.AiDraftRepository;
import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.common.config.exception.ConflictException;
import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * AI-02: AI viết phần Giới thiệu hoặc mô tả dự án của CV, chỉ từ dữ kiện hồ sơ.
 * Không dùng @Transactional: các lời gọi HTTP (profile-service, company-service, AI) không chạy trong transaction DB.
 */
@Service
@RequiredArgsConstructor
public class CvWriteService {

    private final ProfileCvClient profile;
    private final CompanyMatchClient company;
    private final AiService aiService;
    private final AiDraftRepository drafts;
    private final Clock clock;

    public AiDraftResponse write(UUID userId, UUID cvId, AiWriteRequest req, String authorization) {
        boolean isProject = req.section() == Section.PROJECT;
        if (isProject != (req.projectId() != null)) {
            throw new BadRequestException("projectId bắt buộc khi section là PROJECT và phải bỏ trống khi là SUMMARY.");
        }
        Cv cv = profile.cv(cvId, authorization);
        // Che ngay từ đây để bản lưu, bản gửi mô hình và bản đối chiếu là một.
        String evidence = PiiMasker.mask(isProject ? CvWriteText.projectEvidence(cv, req.projectId())
                : CvWriteText.summaryEvidence(cv));
        String position = PiiMasker.mask(cv.targetPosition());
        // Chỉ nhấn kỹ năng JD cần mà hồ sơ có; kỹ năng còn thiếu không đưa vào prompt để mô hình khỏi nhận vơ.
        List<String> emphasized = req.jobId() == null ? List.of()
                : company.jobSkills(req.jobId(), authorization).stream()
                        .filter(skill -> CvFactChecker.mentions(evidence, skill)).toList();
        List<String> catalog = profile.skillNames();

        String reply = aiService.call(userId, AiFeature.CV,
                CvWriteText.prompt(req.section(), position, emphasized, evidence)).text();

        AiDraft draft = new AiDraft();
        draft.setUserId(userId);
        draft.setCvId(cvId);
        draft.setSection(req.section());
        draft.setProjectId(req.projectId());
        draft.setTargetJobId(req.jobId());
        draft.setInputSnapshot(new InputSnapshot(position, emphasized, evidence));
        draft.setOutput(CvWriteText.clean(reply));
        draft.setWarnings(CvFactChecker.check(draft.getOutput(), evidence, position, catalog));
        draft.setStatus(Status.DRAFT);
        draft.setCreatedAt(Instant.now(clock));
        return AiDraftResponse.of(drafts.save(draft));
    }

    public List<AiDraftResponse> history(UUID userId, UUID cvId) {
        return drafts.findByCvIdAndUserIdOrderByCreatedAtDesc(cvId, userId).stream().map(AiDraftResponse::of).toList();
    }

    /** Ghi CV trước, đổi trạng thái sau: ghi lỗi thì bản nháp vẫn là DRAFT để bấm lại; ghi lại lần nữa không đổi kết quả. */
    public AiDraftResponse accept(UUID userId, UUID draftId, String authorization) {
        AiDraft draft = openDraft(userId, draftId);
        profile.saveText(draft.getCvId(), draft.getProjectId(), draft.getOutput(), authorization);
        draft.setStatus(Status.ACCEPTED);
        return AiDraftResponse.of(drafts.save(draft));
    }

    public AiDraftResponse discard(UUID userId, UUID draftId) {
        AiDraft draft = openDraft(userId, draftId);
        draft.setStatus(Status.DISCARDED);
        return AiDraftResponse.of(drafts.save(draft));
    }

    private AiDraft openDraft(UUID userId, UUID draftId) {
        AiDraft draft = drafts.findByIdAndUserId(draftId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy bản nháp."));
        if (draft.getStatus() != Status.DRAFT) {
            throw new ConflictException("Bản nháp này đã được dùng hoặc đã bỏ.");
        }
        return draft;
    }
}
