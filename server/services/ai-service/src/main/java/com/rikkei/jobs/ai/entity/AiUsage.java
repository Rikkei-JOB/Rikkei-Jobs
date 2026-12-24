package com.rikkei.jobs.ai.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.LocalDate;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Số lần gọi mô hình của một tài khoản trong một ngày (giờ Việt Nam). Chỉ ghi bằng câu SQL nguyên tử ở repository. */
@Entity
@Table(name = "ai_usage")
@IdClass(AiUsage.Key.class)
@Getter
@NoArgsConstructor
public class AiUsage {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Id
    @Column(name = "usage_date")
    private LocalDate usageDate;

    private int count;

    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class Key implements Serializable {
        private UUID userId;
        private LocalDate usageDate;
    }
}
