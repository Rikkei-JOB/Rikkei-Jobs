package com.rikkei.jobs.learning.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Lộ trình học bổ sung khoảng thiếu của một ứng viên theo một mục tiêu (vị trí hoặc tin tuyển dụng). */
@Entity
@Table(name = "learning_paths")
@Getter
@Setter
@NoArgsConstructor
public class LearningPath {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id")
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "target_type", nullable = false, length = 16)
    private TargetType targetType;

    @Column(name = "target_id", nullable = false)
    private UUID targetId;

    /** Mức sẵn sàng (0..100) tại thời điểm tạo lộ trình. */
    @Column(name = "readiness_at_start", nullable = false)
    private int readinessAtStart;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private LearningPathStatus status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** Thời điểm lưu trữ; chỉ có khi status = ARCHIVED. */
    @Column(name = "archived_at")
    private Instant archivedAt;

    /** Bằng userId khi ACTIVE, null khi ARCHIVED; cột UNIQUE đảm bảo mỗi người chỉ có một lộ trình ACTIVE. */
    @Column(name = "active_user_id")
    private UUID activeUserId;
}
