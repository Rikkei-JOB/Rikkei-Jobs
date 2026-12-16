package com.rikkei.jobs.learning.service;

import com.rikkei.jobs.learning.client.JobRequirement;
import com.rikkei.jobs.learning.dto.response.TargetSkillsResponse;
import com.rikkei.jobs.learning.entity.CandidateTarget;
import com.rikkei.jobs.learning.entity.TargetType;
import com.rikkei.jobs.learning.repository.CandidateTargetRepository;
import com.rikkei.jobs.learning.service.TargetRequirementResolver.ResolvedTarget;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Dịch vụ nội bộ đọc mục tiêu của ứng viên và danh sách kỹ năng của vị trí mục tiêu (không gọi company-service). */
@Service
@RequiredArgsConstructor
public class InternalTargetService {

    private final CandidateTargetRepository candidateTargets;
    private final TargetRequirementResolver resolver;

    /**
     * Trả loại mục tiêu, tên vị trí và danh sách mã kỹ năng yêu cầu (loại trùng, giữ nguyên thứ tự) của ứng viên.
     * Nếu mục tiêu là JD ({@link TargetType#JOB}) thì trả danh sách rỗng mà không phân giải sang company-service.
     */
    @Transactional(readOnly = true)
    public TargetSkillsResponse targetSkills(UUID userId) {
        Optional<CandidateTarget> found = candidateTargets.findById(userId);
        if (found.isEmpty()) {
            return new TargetSkillsResponse(null, null, List.of());
        }

        CandidateTarget target = found.get();
        if (target.getPositionId() == null) {
            return new TargetSkillsResponse(TargetType.JOB, null, List.of());
        }

        ResolvedTarget resolved = resolver.resolve(userId, null);
        List<UUID> skillIds = resolved.requirements().stream()
                .map(JobRequirement::skillId)
                .distinct()
                .toList();
        return new TargetSkillsResponse(TargetType.POSITION, resolved.name(), skillIds);
    }
}
