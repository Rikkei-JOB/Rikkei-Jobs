package com.rikkei.jobs.company.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.*;

/** DN-03: một ứng viên HR quan tâm cho một JD. Dùng chung cả công ty; createdBy chỉ ghi lại ai thêm. */
@Entity
@Table(name = "shortlists")
@Getter @Setter @NoArgsConstructor
public class Shortlist {
    @Id private UUID id;
    @Column(name = "job_id", nullable = false) private UUID jobId;
    @Column(name = "user_id", nullable = false) private UUID userId;
    @Column(length = 1000) private String note;
    @Column(name = "created_by", nullable = false) private UUID createdBy;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
}
