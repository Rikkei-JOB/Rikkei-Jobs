package com.rikkei.jobs.learning.service;

import com.rikkei.jobs.learning.entity.Enrollment;
import com.rikkei.jobs.learning.entity.LearningPathStatus;
import com.rikkei.jobs.learning.entity.LearningPathStep;
import com.rikkei.jobs.learning.entity.StepStatus;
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

    /** Cập nhật trạng thái các bước chưa DONE của lộ trình ACTIVE theo ghi danh của chính {@code userId}. */
    @Transactional
    public void reconcile(UUID userId) {
        var active = paths.findByUserIdAndStatus(userId, LearningPathStatus.ACTIVE);
        if (active.isEmpty()) {
            return;
        }
        List<LearningPathStep> pathSteps = steps.findByPathIdOrderByStepOrder(active.get().getId());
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
}
