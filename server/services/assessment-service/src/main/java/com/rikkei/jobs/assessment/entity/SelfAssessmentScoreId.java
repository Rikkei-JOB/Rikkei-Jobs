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

/** Khoá chính ghép của điểm tự đánh giá: (phiếu tự đánh giá, kỹ năng trong danh mục profile-service). */
@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class SelfAssessmentScoreId implements Serializable {

    @Column(name = "assessment_id", nullable = false)
    private UUID assessmentId;

    @Column(name = "skill_id", nullable = false)
    private UUID skillId;
}
