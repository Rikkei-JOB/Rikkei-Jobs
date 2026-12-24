package com.rikkei.jobs.recruitment.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.*;

@Entity @Table(name="internship_placements",schema="recruitment")
@Getter @Setter @NoArgsConstructor
public class InternshipPlacement {
    @Id private UUID id;
    @Column(name="job_id",nullable=false) private UUID jobId;
    @Column(name="user_id",nullable=false) private UUID userId;
    @Column(name="application_id",nullable=false) private UUID applicationId;
    @Column(name="batch_id",nullable=false,length=100) private String batchId;
    @Column(nullable=false,length=20) private String status;
    @Column(name="placed_by",nullable=false) private UUID placedBy;
    @Column(name="placed_at",nullable=false) private Instant placedAt;
    @Column(name="cancelled_by") private UUID cancelledBy;
    @Column(name="cancelled_at") private Instant cancelledAt;
}
