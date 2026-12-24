package com.rikkei.jobs.profile.entity;

import jakarta.persistence.*;
import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;
import lombok.*;

/** AI-02: đoạn văn riêng của một CV, thay cho phần Giới thiệu hoặc mô tả dự án đọc từ hồ sơ. */
@Entity @Table(name = "cv_texts") @IdClass(CvText.Key.class)
@Getter @Setter @NoArgsConstructor @AllArgsConstructor
public class CvText {
    @Id @Column(name = "cv_id") private UUID cvId;
    /** Id dự án; với phần Giới thiệu là chính cvId. */
    @Id @Column(name = "target_id") private UUID targetId;
    @Column(nullable = false, length = 5000) private String content;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt;

    @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode
    public static class Key implements Serializable {
        private UUID cvId;
        private UUID targetId;
    }
}
