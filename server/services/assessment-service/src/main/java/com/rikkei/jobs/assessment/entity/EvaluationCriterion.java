package com.rikkei.jobs.assessment.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Một tiêu chí của mẫu phiếu; gắn với mã kỹ năng của profile-service (không khoá ngoại chéo service). */
@Entity
@Table(name = "evaluation_criteria")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class EvaluationCriterion {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "template_id", nullable = false)
    private UUID templateId;

    @Column(name = "skill_code", nullable = false, length = 100)
    private String skillCode;

    @Column(name = "description", nullable = false, length = 500)
    private String description;

    @Column(name = "weight", nullable = false, precision = 20, scale = 12)
    private BigDecimal weight;

    /** Thứ tự hiển thị do ADMIN sắp (NT-12); tiêu chí seed để 0 và xếp theo id. */
    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @PrePersist
    void onCreate() {
        if (id == null) {
            id = UUID.randomUUID();
        }
    }
}
