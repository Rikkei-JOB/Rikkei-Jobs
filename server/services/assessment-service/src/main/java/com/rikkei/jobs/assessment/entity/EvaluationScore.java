package com.rikkei.jobs.assessment.entity;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Điểm (0..100) của một tiêu chí trong một phiếu. */
@Entity
@Table(name = "evaluation_scores")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class EvaluationScore {

    @EmbeddedId
    private EvaluationScoreId id;

    /** Null khi phiếu nháp mới có nhận xét, chưa chấm điểm; phiếu SUBMITTED luôn có điểm. */
    @Column(name = "score")
    private Integer score;

    @Column(name = "comment", columnDefinition = "TEXT")
    private String comment;
}
