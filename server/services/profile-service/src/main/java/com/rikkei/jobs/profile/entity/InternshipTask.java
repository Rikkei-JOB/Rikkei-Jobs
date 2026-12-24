package com.rikkei.jobs.profile.entity;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity @Table(name = "internship_tasks")
@Getter @Setter @NoArgsConstructor
public class InternshipTask {
    @Id private UUID id;
    @Column(name = "internship_id", nullable = false) private UUID internshipId;
    @Column(name = "external_task_id", nullable = false, length = 100) private String externalTaskId;
    @Column(nullable = false) private String title;
    @Column(name = "accepted_score", precision = 20, scale = 12) private BigDecimal acceptedScore;
    @Column(name = "accepted_at") private Instant acceptedAt;
}
