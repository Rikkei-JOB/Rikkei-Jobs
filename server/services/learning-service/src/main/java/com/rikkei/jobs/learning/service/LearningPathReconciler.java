package com.rikkei.jobs.learning.service;

import com.rikkei.jobs.learning.entity.CandidateTarget;
import com.rikkei.jobs.learning.entity.Enrollment;
import com.rikkei.jobs.learning.entity.LearningPath;
import com.rikkei.jobs.learning.entity.LearningPathStatus;
import com.rikkei.jobs.learning.entity.LearningPathStep;
import com.rikkei.jobs.learning.entity.StepStatus;
import com.rikkei.jobs.learning.entity.TargetType;
import com.rikkei.jobs.learning.repository.CandidateTargetRepository;
import com.rikkei.jobs.learning.repository.EnrollmentRepository;
import com.rikkei.jobs.learning.repository.LearningPathRepository;
import com.rikkei.jobs.learning.repository.LearningPathStepRepository;
import com.rikkei.jobs.learning.util.StepStatusRule;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Đối chiếu trạng thái các bước của lộ trình {@code ACTIVE} với bảng ghi danh (idempotent, không gọi HTTP).
 *
 * <p>Bước đã {@code DONE} không bao giờ đổi, kể cả khi ghi danh bị đồng bộ lùi.
 */
@Component
@RequiredArgsConstructor
public class LearningPathReconciler {

    private final LearningPathRepository paths;
    private final LearningPathStepRepository steps;
    private final EnrollmentRepository enrollments;
    private final CandidateTargetRepository candidateTargets;

    /** Lưu trữ lộ trình nếu lệch mục tiêu; ngược lại cập nhật trạng thái các bước chưa DONE của lộ trình ACTIVE theo ghi danh của chính {@code userId}. */
    @Transactional
    public void reconcile(UUID userId) {
        var active = paths.findByUserIdAndStatus(userId, LearningPathStatus.ACTIVE);
        if (active.isEmpty()) {
            return;
        }
        LearningPath path = active.get();
        // Mục tiêu đã lưu không còn khớp lộ trình: lưu trữ lộ trình, không đụng tới các bước.
        var saved = candidateTargets.findById(userId);
        if (saved.isPresent() && !matches(path, saved.get())) {
            path.setStatus(LearningPathStatus.ARCHIVED);
            path.setArchivedAt(Instant.now());
            path.setActiveUserId(null);
            paths.save(path);
            return;
        }
        List<LearningPathStep> pathSteps = steps.findByPathIdOrderByStepOrder(path.getId());
        // Danh sách đã sắp mới nhất trước nên putIfAbsent giữ bản ghi danh mới nhất của mỗi khoá.
        Map<String, Enrollment> byCourse = new HashMap<>();
        for (Enrollment e : enrollments.findByUserIdOrderByEnrolledAtDesc(userId)) {
            byCourse.putIfAbsent(e.getLmsCourseId(), e);
        }
        Instant now = Instant.now();
        for (LearningPathStep step : pathSteps) {
            if (step.getStatus() == StepStatus.DONE) {
                continue;
            }
            Enrollment enrollment = byCourse.get(step.getLmsCourseId());
            StepStatus target = StepStatusRule.initialStatus(enrollment);
            if (target == StepStatus.DONE) {
                step.setStatus(StepStatus.DONE);
                step.setDoneAt(StepStatusRule.doneAt(enrollment, now));
                steps.save(step);
            } else if (target != step.getStatus()) {
                step.setStatus(target);
                step.setDoneAt(null);
                steps.save(step);
            }
        }
    }

    /** Lộ trình khớp mục tiêu khi cùng loại (vị trí hoặc tin tuyển dụng) và cùng id. */
    private static boolean matches(LearningPath path, CandidateTarget target) {
        UUID expected = path.getTargetType() == TargetType.POSITION ? target.getPositionId()
                : path.getTargetType() == TargetType.JOB ? target.getJobId() : null;
        return expected != null && expected.equals(path.getTargetId());
    }
}
