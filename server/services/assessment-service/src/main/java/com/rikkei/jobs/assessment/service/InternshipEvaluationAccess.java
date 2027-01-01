package com.rikkei.jobs.assessment.service;

import com.rikkei.jobs.assessment.client.EvaluationIdentityClient;
import com.rikkei.jobs.assessment.client.PmEvaluationAssignmentClient;
import com.rikkei.jobs.assessment.config.EvaluationLinkException;
import com.rikkei.jobs.assessment.repository.EvaluationBatchRepository;
import com.rikkei.jobs.common.config.exception.BadRequestException;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class InternshipEvaluationAccess {
    private final EvaluationBatchRepository batches;
    private final EvaluationIdentityClient identity;
    private final PmEvaluationAssignmentClient pm;

    public void requireAssignment(String lmsUserId, String pmBatchId, String mentorEmail) {
        if (!pm.matches(lmsUserId, pmBatchId, mentorEmail)) {
            throw new EvaluationLinkException(HttpStatus.FORBIDDEN, "EVALUATION_ASSIGNMENT_MISMATCH",
                    "Mentor không được phân công cho thực tập sinh trong đợt này");
        }
    }

    /** Mentor đang được lms-pm phân công cho thực tập sinh trong đợt; trả lỗi 403 nếu không. */
    public void requireCurrentAssignment(UUID candidateId, UUID batchId, UUID mentorId) {
        requireAssignment(candidateId, batches.findById(batchId).orElseThrow(InternshipEvaluationAccess::unmapped), mentorId);
    }

    private void requireAssignment(UUID candidateId, EvaluationBatchRepository.Batch batch, UUID mentorId) {
        requireAssignment(identity.candidateLmsId(candidateId), batch.pmCode(), identity.mentorEmail(mentorId));
    }

    private static EvaluationLinkException unmapped() {
        return new EvaluationLinkException(HttpStatus.CONFLICT, "EVALUATION_BATCH_UNMAPPED",
                "Đợt thực tập chưa có ánh xạ đánh giá");
    }

    public void authorizeCreation(UUID candidateId, UUID batchId, UUID mentorId, UUID templateId,
            boolean allowUnconfiguredBatch) {
        authorize(candidateId, batchId, mentorId, templateId, true, allowUnconfiguredBatch);
    }

    public void authorizeSubmission(UUID candidateId, UUID batchId, UUID mentorId, UUID templateId,
            boolean allowUnconfiguredBatch) {
        authorize(candidateId, batchId, mentorId, templateId, false, allowUnconfiguredBatch);
    }

    private void authorize(UUID candidateId, UUID batchId, UUID mentorId, UUID templateId, boolean lockBatch,
            boolean allowUnconfiguredBatch) {
        if (batchId == null) {
            throw new BadRequestException("Cần chọn đợt khi tạo hoặc gửi phiếu thực tập");
        }
        var batch = (lockBatch ? batches.lockForId(batchId) : batches.findById(batchId))
                .orElseThrow(InternshipEvaluationAccess::unmapped);
        requireAssignment(candidateId, batch, mentorId);
        if (batch.templateId() == null && allowUnconfiguredBatch) {
            return;
        }
        if (!Objects.equals(batch.templateId(), templateId)) {
            throw new EvaluationLinkException(HttpStatus.CONFLICT, "EVALUATION_TEMPLATE_MISMATCH",
                    "Mẫu phiếu không khớp với cấu hình của đợt thực tập");
        }
    }
}
