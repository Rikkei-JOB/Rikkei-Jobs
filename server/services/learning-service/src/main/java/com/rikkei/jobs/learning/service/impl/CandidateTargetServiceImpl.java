package com.rikkei.jobs.learning.service.impl;

import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.learning.client.JobRequirements;
import com.rikkei.jobs.learning.client.JobSkillClient;
import com.rikkei.jobs.learning.dto.request.SetTargetRequest;
import com.rikkei.jobs.learning.dto.response.TargetResponse;
import com.rikkei.jobs.learning.entity.CandidateTarget;
import com.rikkei.jobs.learning.entity.TargetPosition;
import com.rikkei.jobs.learning.exception.LearningErrorCode;
import com.rikkei.jobs.learning.exception.LearningException;
import com.rikkei.jobs.learning.mapper.TargetMapper;
import com.rikkei.jobs.learning.repository.CandidateTargetRepository;
import com.rikkei.jobs.learning.repository.TargetPositionRepository;
import com.rikkei.jobs.learning.service.CandidateTargetService;
import com.rikkei.jobs.learning.service.LearningPathReconciler;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/** Triển khai dịch vụ chọn và xem lại mục tiêu nghề nghiệp của ứng viên. */
@Slf4j
@Service
@RequiredArgsConstructor
public class CandidateTargetServiceImpl implements CandidateTargetService {

    private static final String POSITION_NOT_FOUND = "Không tìm thấy vị trí mục tiêu";

    private final CandidateTargetRepository candidateTargets;
    private final TargetPositionRepository targetPositions;
    private final JobSkillClient jobSkillClient;
    private final TargetMapper targetMapper;
    private final LearningPathReconciler reconciler;

    @Override
    public TargetResponse setTarget(UUID userId, SetTargetRequest request) {
        if (request == null || !request.isExactlyOneTarget()) {
            throw new BadRequestException("Chỉ chọn đúng một trong positionId hoặc jobId");
        }
        if (request.positionId() != null) {
            TargetPosition position = targetPositions
                    .findById(request.positionId())
                    .orElseThrow(() -> new ResourceNotFoundException(POSITION_NOT_FOUND));
            saveTarget(userId, position.getId(), null);
            archiveDriftedPath(userId);
            return targetMapper.toTarget(position);
        }

        UUID jobId = request.jobId();
        JobRequirements requirements = jobSkillClient.jobRequirements(jobId);
        saveTarget(userId, null, jobId);
        archiveDriftedPath(userId);
        return targetMapper.toJobTarget(jobId, requirements.title());
    }

    @Override
    public TargetResponse currentTarget(UUID userId) {
        CandidateTarget target = candidateTargets
                .findById(userId)
                .orElseThrow(() -> new LearningException(
                        LearningErrorCode.TARGET_NOT_SET,
                        LearningErrorCode.TARGET_NOT_SET.defaultMessage()));

        if (target.getPositionId() != null) {
            TargetPosition position = targetPositions
                    .findById(target.getPositionId())
                    .orElseThrow(() -> new ResourceNotFoundException(POSITION_NOT_FOUND));
            return targetMapper.toTarget(position);
        }

        UUID jobId = target.getJobId();
        try {
            JobRequirements requirements = jobSkillClient.jobRequirements(jobId);
            return targetMapper.toJobTarget(jobId, requirements.title());
        } catch (ResourceNotFoundException ex) {
            return targetMapper.toJobTarget(jobId, null);
        }
    }

    /** Đóng lộ trình ACTIVE lệch mục tiêu mới; lỗi ở đây không được làm hỏng việc đổi mục tiêu (GET sẽ tự đối chiếu lại). */
    private void archiveDriftedPath(UUID userId) {
        try {
            reconciler.reconcile(userId);
        } catch (RuntimeException ex) {
            log.warn("Không lưu trữ được lộ trình lệch mục tiêu của user {}", userId, ex);
        }
    }

    private void saveTarget(UUID userId, UUID positionId, UUID jobId) {
        try {
            upsertTarget(userId, positionId, jobId);
        } catch (DataIntegrityViolationException ex) {
            // Hai yêu cầu lần đầu đồng thời cùng chèn khoá chính user_id: dòng đã tồn tại sau khi yêu cầu
            // kia commit, nên thử lại dạng cập nhật (ghi đè mục tiêu, người ghi sau thắng).
            upsertTarget(userId, positionId, jobId);
        }
    }

    private void upsertTarget(UUID userId, UUID positionId, UUID jobId) {
        CandidateTarget target = candidateTargets.findById(userId).orElseGet(() -> {
            CandidateTarget created = new CandidateTarget();
            created.setUserId(userId);
            return created;
        });
        target.setPositionId(positionId);
        target.setJobId(jobId);
        target.setChosenAt(Instant.now());
        candidateTargets.save(target);
    }
}
