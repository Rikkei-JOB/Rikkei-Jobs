package com.rikkei.jobs.assessment.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Mẫu phiếu đánh giá (do hệ thống seed). */
@Entity
@Table(name = "evaluation_templates")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class EvaluationTemplate {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "name", nullable = false, length = 255)
    private String name;

    /** Vị trí/ngành áp dụng; null nghĩa là dùng chung. */
    @Column(name = "position", length = 255)
    private String position;

    @Enumerated(EnumType.STRING)
    @Column(name = "context", nullable = false, length = 20)
    private EvaluationContext context;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @PrePersist
    void onCreate() {
        if (id == null) {
            id = UUID.randomUUID();
        }
    }
}
