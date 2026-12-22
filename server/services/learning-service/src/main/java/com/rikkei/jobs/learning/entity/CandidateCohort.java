package com.rikkei.jobs.learning.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Bản sao tên, lớp, khoá của ứng viên từ profile-service; khoá chính là userId gán tay. */
@Entity
@Table(name = "candidate_cohorts")
@Getter
@Setter
@NoArgsConstructor
public class CandidateCohort {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "full_name", nullable = false, length = 255)
    private String fullName;

    @Column(name = "class_code", nullable = false, length = 100)
    private String classCode;

    @Column(name = "course_name", nullable = false, length = 255)
    private String courseName;

    /** Thời điểm đồng bộ cuối cùng của dòng này. */
    @Column(name = "synced_at", nullable = false)
    private Instant syncedAt;
}
