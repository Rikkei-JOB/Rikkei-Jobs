package com.rikkei.jobs.learning.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Kết quả phân tích khoảng thiếu của một ứng viên theo từng kỹ năng của một mục tiêu. */
@Entity
@Table(name = "gap_results")
@IdClass(GapResultId.class)
@Getter
@Setter
@NoArgsConstructor
public class GapResult {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Id
    @Enumerated(EnumType.STRING)
    @Column(name = "target_type")
    private TargetType targetType;

    @Id
    @Column(name = "target_id")
    private UUID targetId;

    @Id
    @Column(name = "skill_id")
    private UUID skillId;

    @Column(nullable = false)
    private boolean mandatory;

    @Column(nullable = false)
    private int required;

    // "current" là từ khoá dành riêng của SQL nên cột được đặt tên có dấu nháy ở V1.
    @Column(name = "current", nullable = false, precision = 5, scale = 2)
    private BigDecimal current;

    @Column(nullable = false, precision = 5, scale = 2)
    private BigDecimal gap;

    @Column(name = "computed_at", nullable = false)
    private Instant computedAt;

    public GapResult(UUID userId, TargetType targetType, UUID targetId, UUID skillId, boolean mandatory,
            int required, BigDecimal current, BigDecimal gap, Instant computedAt) {
        this.userId = userId;
        this.targetType = targetType;
        this.targetId = targetId;
        this.skillId = skillId;
        this.mandatory = mandatory;
        this.required = required;
        this.current = current;
        this.gap = gap;
        this.computedAt = computedAt;
    }
}
