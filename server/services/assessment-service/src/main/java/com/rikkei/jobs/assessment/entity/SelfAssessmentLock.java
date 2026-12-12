package com.rikkei.jobs.assessment.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Hàng khoá theo người dùng: khoá hàng này để các lần nộp tự đánh giá của cùng một người chạy lần lượt. */
@Entity
@Table(name = "self_assessment_locks")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class SelfAssessmentLock {

    @Id
    @Column(name = "user_id", nullable = false)
    private UUID userId;
}
