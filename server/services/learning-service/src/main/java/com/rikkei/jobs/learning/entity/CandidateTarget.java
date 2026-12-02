package com.rikkei.jobs.learning.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Mục tiêu hiện tại của ứng viên (mỗi người một dòng): chọn vị trí mẫu hoặc một JD, cái còn lại để null. */
@Entity
@Table(name = "candidate_targets")
@Getter
@Setter
@NoArgsConstructor
public class CandidateTarget {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "position_id")
    private UUID positionId;

    @Column(name = "job_id")
    private UUID jobId;

    @Column(name = "chosen_at", nullable = false)
    private Instant chosenAt;

    public CandidateTarget(UUID userId, UUID positionId, UUID jobId, Instant chosenAt) {
        this.userId = userId;
        this.positionId = positionId;
        this.jobId = jobId;
        this.chosenAt = chosenAt;
    }
}
