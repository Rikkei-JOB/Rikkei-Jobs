package com.rikkei.jobs.company.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Một lượt xem chi tiết một JD (UT-05). Chỉ thêm, không sửa. user_id null nghĩa là khách chưa đăng nhập. */
@Entity
@Table(name = "job_views")
@Getter
@NoArgsConstructor
public class JobView {

    @Id
    private UUID id;

    @Column(name = "job_id", nullable = false, updatable = false)
    private UUID jobId;

    /** Người dùng đã đăng nhập; null với khách. Không khoá ngoại vì thuộc identity-service. */
    @Column(name = "user_id", updatable = false)
    private UUID userId;

    @Column(name = "viewed_at", nullable = false, updatable = false)
    private Instant viewedAt;

    public JobView(UUID jobId, UUID userId, Instant viewedAt) {
        this.jobId = jobId;
        this.userId = userId;
        this.viewedAt = viewedAt;
    }

    @PrePersist
    void onCreate() {
        if (id == null) {
            id = UUID.randomUUID();
        }
    }
}
