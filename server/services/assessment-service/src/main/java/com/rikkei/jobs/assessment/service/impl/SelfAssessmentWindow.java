package com.rikkei.jobs.assessment.service.impl;

import com.rikkei.jobs.assessment.entity.SelfAssessment;
import com.rikkei.jobs.assessment.repository.SelfAssessmentRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

/** Cửa sổ giới hạn tần suất tự đánh giá: mỗi ứng viên chỉ được gửi một lần trong 7 ngày. */
@Component
public class SelfAssessmentWindow {

    public static final Duration WINDOW = Duration.ofDays(7);

    private final SelfAssessmentRepository selfAssessmentRepository;
    private final Clock clock;

    public SelfAssessmentWindow(@Lazy SelfAssessmentRepository selfAssessmentRepository, Clock clock) {
        this.selfAssessmentRepository = selfAssessmentRepository;
        this.clock = clock;
    }

    /** Thời điểm sớm nhất được gửi tiếp; rỗng khi được phép gửi ngay. */
    public Optional<Instant> nextAllowedAt(UUID userId) {
        return selfAssessmentRepository.findFirstByUserIdOrderBySubmittedAtDesc(userId)
                .map(SelfAssessment::getSubmittedAt)
                .map(last -> last.plus(WINDOW))
                .filter(next -> clock.instant().isBefore(next));
    }
}
