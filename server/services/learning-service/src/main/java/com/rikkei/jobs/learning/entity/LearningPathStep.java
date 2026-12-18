package com.rikkei.jobs.learning.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Một bước (khoá học LMS) của lộ trình học; khoá chính ghép (pathId, stepOrder), stepOrder bắt đầu từ 1. */
@Entity
@Table(name = "learning_path_steps")
@IdClass(LearningPathStepId.class)
@Getter
@Setter
@NoArgsConstructor
public class LearningPathStep {

    @Id
    @Column(name = "path_id")
    private UUID pathId;

    @Id
    @Column(name = "step_order")
    private int stepOrder;

    @Column(name = "skill_id", nullable = false)
    private UUID skillId;

    /** Mã khoá học bên LMS. */
    @Column(name = "lms_course_id", nullable = false, length = 100)
    private String lmsCourseId;

    @Column(name = "mandatory", nullable = false)
    private boolean mandatory;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private StepStatus status;

    /** Thời điểm hoàn thành; chỉ có khi status = DONE. */
    @Column(name = "done_at")
    private Instant doneAt;
}
