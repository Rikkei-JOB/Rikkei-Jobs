package com.rikkei.jobs.assessment.entity;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Điểm tự khai (0..100) của một kỹ năng trong một lần tự đánh giá. */
@Entity
@Table(name = "self_assessment_scores")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class SelfAssessmentScore {

    @EmbeddedId
    private SelfAssessmentScoreId id;

    @Column(name = "score", nullable = false)
    private int score;

    @Column(name = "note", columnDefinition = "TEXT")
    private String note;
}
