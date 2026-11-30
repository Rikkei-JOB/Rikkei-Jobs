package com.rikkei.jobs.assessment.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Khoá chính ghép của điểm tiêu chí: (phiếu, tiêu chí). */
@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class EvaluationScoreId implements Serializable {

    @Column(name = "evaluation_id", nullable = false)
    private UUID evaluationId;

    @Column(name = "criterion_id", nullable = false)
    private UUID criterionId;
}
