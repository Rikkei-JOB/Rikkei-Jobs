package com.rikkei.jobs.learning.service.impl;

import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.learning.client.CatalogSkill;
import com.rikkei.jobs.learning.client.SkillCatalogClient;
import com.rikkei.jobs.learning.dto.response.LearningPathResponse;
import com.rikkei.jobs.learning.dto.response.SkillRefResponse;
import com.rikkei.jobs.learning.dto.response.TargetResponse;
import com.rikkei.jobs.learning.entity.Enrollment;
import com.rikkei.jobs.learning.entity.LearningPath;
import com.rikkei.jobs.learning.entity.LearningPathStatus;
import com.rikkei.jobs.learning.entity.LearningPathStep;
import com.rikkei.jobs.learning.entity.SkillCourseMapping;
import com.rikkei.jobs.learning.entity.TargetPosition;
import com.rikkei.jobs.learning.entity.TargetType;
import com.rikkei.jobs.learning.mapper.GapAnalysisMapper;
import com.rikkei.jobs.learning.mapper.LearningPathMapper;
import com.rikkei.jobs.learning.repository.EnrollmentRepository;
import com.rikkei.jobs.learning.repository.LearningPathRepository;
import com.rikkei.jobs.learning.repository.LearningPathStepRepository;
import com.rikkei.jobs.learning.repository.SkillCourseMappingRepository;
import com.rikkei.jobs.learning.repository.TargetPositionRepository;
import com.rikkei.jobs.learning.repository.UpskillingQueryRepository;
import com.rikkei.jobs.learning.repository.UpskillingQueryRepository.GapRow;
import com.rikkei.jobs.learning.repository.UpskillingQueryRepository.TargetRow;
import com.rikkei.jobs.learning.service.StaffLearningPathService;
import com.rikkei.jobs.learning.util.GapCalculator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Cán bộ xem lộ trình ACTIVE đã lưu của ứng viên. Chỉ đọc DB và danh mục kỹ năng: không đối chiếu,
 * không đồng bộ ghi danh, không gọi LMS/profile, không ghi gì. Cố ý không dùng {@code @Transactional}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StaffLearningPathServiceImpl implements StaffLearningPathService {

    private final LearningPathRepository learningPathRepository;
    private final LearningPathStepRepository stepRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final SkillCourseMappingRepository skillCourseMappingRepository;
    private final TargetPositionRepository targetPositionRepository;
    private final UpskillingQueryRepository upskillingQueryRepository;
    private final SkillCatalogClient catalogClient;
    private final GapAnalysisMapper gapAnalysisMapper;
    private final LearningPathMapper mapper;

    @Override
    public LearningPathResponse get(UUID userId) {
        // (1) Chỉ lộ trình ACTIVE; ARCHIVED hoặc chưa có đều là 404.
        LearningPath path = learningPathRepository.findByUserIdAndStatus(userId, LearningPathStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Ứng viên chưa có lộ trình học"));

        // (2) Bước, ghi danh mới nhất theo từng khoá, ánh xạ khoá học.
        List<LearningPathStep> steps = stepRepository.findByPathIdOrderByStepOrder(path.getId());
        Map<String, Enrollment> enrollmentsByCourse = new HashMap<>();
        for (Enrollment enrollment : enrollmentRepository.findByUserIdOrderByEnrolledAtDesc(userId)) {
            enrollmentsByCourse.putIfAbsent(enrollment.getLmsCourseId(), enrollment);
        }
        List<UUID> skillIds = steps.stream().map(LearningPathStep::getSkillId).distinct().toList();
        List<SkillCourseMapping> mappings =
                skillIds.isEmpty() ? List.of() : skillCourseMappingRepository.findBySkillIdIn(skillIds);

        // (3) Danh mục kỹ năng: lỗi thì rơi về mã kỹ năng, không làm hỏng phản hồi.
        Map<UUID, CatalogSkill> catalog;
        try {
            catalog = catalogClient.catalog();
        } catch (RuntimeException e) {
            log.warn("Không lấy được danh mục kỹ năng khi cán bộ xem lộ trình");
            catalog = Map.of();
        }
        Map<UUID, SkillRefResponse> skills = new LinkedHashMap<>();
        for (UUID id : skillIds) {
            skills.putIfAbsent(id, gapAnalysisMapper.skillRef(id, catalog));
        }

        // (4) Mục tiêu của lộ trình; tên chỉ có với vị trí mẫu.
        String targetName = null;
        if (path.getTargetType() == TargetType.POSITION) {
            targetName = targetPositionRepository.findById(path.getTargetId())
                    .map(TargetPosition::getName)
                    .orElse(null);
        }
        TargetResponse target = new TargetResponse(path.getTargetType(), path.getTargetId(), targetName);

        return mapper.toDetailResponse(path, steps, target, currentReadiness(userId, path), skills, mappings,
                enrollmentsByCourse, List.of(), null, null);
    }

    /** Mức sẵn sàng hiện tại từ ảnh chụp gap_results, chỉ khi mục tiêu hiện hành trùng mục tiêu của lộ trình. */
    private Integer currentReadiness(UUID userId, LearningPath path) {
        TargetRow current = upskillingQueryRepository.targetsByUser(List.of(userId)).get(userId);
        if (current == null || current.type() != path.getTargetType() || !current.id().equals(path.getTargetId())) {
            return null;
        }
        List<GapRow> rows = upskillingQueryRepository.gapsByUser(List.of(userId)).get(userId);
        if (rows == null || rows.isEmpty()) {
            return null;
        }
        int achieved = (int) rows.stream().filter(r -> r.gap().signum() == 0).count();
        return GapCalculator.readiness(achieved, rows.size());
    }
}
