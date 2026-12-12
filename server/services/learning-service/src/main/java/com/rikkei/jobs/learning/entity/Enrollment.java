package com.rikkei.jobs.learning.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Ghi danh khoá học của ứng viên; mỗi (userId, lmsCourseId) chỉ ghi danh một lần. */
@Entity
@Table(name = "enrollments")
@Getter
@Setter
@NoArgsConstructor
public class Enrollment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id")
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    /** Mã khoá học bên LMS. */
    @Column(name = "lms_course_id", nullable = false, length = 100)
    private String lmsCourseId;

    @Column(name = "skill_id", nullable = false)
    private UUID skillId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private EnrollmentStatus status;

    /** Tiến độ 0..100. */
    @Column(name = "progress", nullable = false)
    private int progress;

    /** Điểm thang 100 (đã nhân 10 từ mock); null khi chưa có. */
    @Column(name = "score", precision = 5, scale = 2)
    private BigDecimal score;

    @Column(name = "enrolled_at", nullable = false)
    private Instant enrolledAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    /** Thời điểm đã ghi bằng chứng sang profile-service; null nếu chưa đồng bộ. */
    @Column(name = "evidence_synced_at")
    private Instant evidenceSyncedAt;
}
