package com.rikkei.jobs.ai.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Một JD đã gợi ý cho ứng viên kèm lời giải thích; dùng lại trong 24 giờ nếu fingerprint không đổi. */
@Entity
@Table(name = "job_recommendations")
@IdClass(JobRecommendation.Key.class)
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class JobRecommendation {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Id
    @Column(name = "job_id")
    private UUID jobId;

    private int score;

    private String explanation;

    @Column(name = "ai_generated")
    private boolean aiGenerated;

    private String fingerprint;

    @Column(name = "created_at")
    private Instant createdAt;

    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class Key implements Serializable {
        private UUID userId;
        private UUID jobId;
    }
}
