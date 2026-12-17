package com.rikkei.jobs.profile.entity.admin;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Một lần admin chỉnh tay điểm kỹ năng của ứng viên (DG-03 M2). removedAt = null nghĩa là đang có hiệu lực. */
@Entity
@Table(name = "score_adjustments")
@Getter
@Setter
@NoArgsConstructor
public class ScoreAdjustment {
    /** Gán bằng UUID.randomUUID() trong code, không tự sinh. */
    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "skill_id", nullable = false)
    private UUID skillId;

    /** Điểm trước khi chỉnh; null nếu chưa có điểm. */
    @Column(name = "old_score", precision = 20, scale = 6)
    private BigDecimal oldScore;

    @Column(name = "new_score", nullable = false, precision = 20, scale = 6)
    private BigDecimal newScore;

    @Column(nullable = false, length = 1000)
    private String reason;

    @Column(name = "admin_id", nullable = false)
    private UUID adminId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "removed_at")
    private Instant removedAt;

    /** Admin đã gỡ/thay thế dòng này; null khi đang hiệu lực hoặc chưa từng bị gỡ. */
    @Column(name = "removed_by")
    private UUID removedBy;
}
