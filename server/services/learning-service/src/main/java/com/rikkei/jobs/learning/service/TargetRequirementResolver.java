package com.rikkei.jobs.learning.service;

import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.learning.client.JobRequirement;
import com.rikkei.jobs.learning.client.JobRequirements;
import com.rikkei.jobs.learning.client.JobSkillClient;
import com.rikkei.jobs.learning.entity.CandidateTarget;
import com.rikkei.jobs.learning.entity.TargetPosition;
import com.rikkei.jobs.learning.entity.TargetType;
import com.rikkei.jobs.learning.exception.LearningErrorCode;
import com.rikkei.jobs.learning.exception.LearningException;
import com.rikkei.jobs.learning.repository.CandidateTargetRepository;
import com.rikkei.jobs.learning.repository.PositionSkillRepository;
import com.rikkei.jobs.learning.repository.TargetPositionRepository;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Đưa mục tiêu của ứng viên (vị trí mẫu đã lưu hoặc JD xem thử/đã lưu) về danh sách yêu cầu kỹ năng thống nhất. */
@Component
@RequiredArgsConstructor
public class TargetRequirementResolver {

    private static final String POSITION_NOT_FOUND = "Không tìm thấy vị trí mục tiêu";

    private final CandidateTargetRepository candidateTargets;
    private final TargetPositionRepository targetPositions;
    private final PositionSkillRepository positionSkills;
    private final JobSkillClient jobSkillClient;

    /** Mục tiêu đã phân giải cùng danh sách yêu cầu kỹ năng dùng cho tính khoảng thiếu. */
    public record ResolvedTarget(
            TargetType type,
            UUID id,
            String name,
            List<JobRequirement> requirements) {}

    /**
     * Xác định mục tiêu cần phân tích (ưu tiên {@code previewJobId} nếu có, ngược lại đọc mục tiêu đã lưu của ứng viên)
     * và chuẩn hoá danh sách kỹ năng yêu cầu về {@link JobRequirement}.
     */
    public ResolvedTarget resolve(UUID userId, UUID previewJobId) {
        if (previewJobId != null) {
            return resolveJob(previewJobId);
        }

        CandidateTarget target = candidateTargets
                .findById(userId)
                .orElseThrow(() -> new LearningException(
                        LearningErrorCode.TARGET_NOT_SET,
                        LearningErrorCode.TARGET_NOT_SET.defaultMessage()));

        if (target.getPositionId() != null) {
            return resolvePosition(target.getPositionId());
        }

        return resolveJob(target.getJobId());
    }

    private ResolvedTarget resolvePosition(UUID positionId) {
        TargetPosition position = targetPositions
                .findById(positionId)
                .orElseThrow(() -> new ResourceNotFoundException(POSITION_NOT_FOUND));
        List<JobRequirement> requirements = positionSkills.findByPositionId(positionId).stream()
                .map(skill -> new JobRequirement(skill.getSkillId(), skill.isMandatory(), skill.getMinScore()))
                .toList();
        return new ResolvedTarget(TargetType.POSITION, positionId, position.getName(), requirements);
    }

    private ResolvedTarget resolveJob(UUID jobId) {
        JobRequirements job = jobSkillClient.jobRequirements(jobId);
        return new ResolvedTarget(TargetType.JOB, jobId, job.title(), job.skills());
    }
}
