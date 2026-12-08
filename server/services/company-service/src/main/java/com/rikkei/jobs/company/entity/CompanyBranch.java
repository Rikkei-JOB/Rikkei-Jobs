package com.rikkei.jobs.company.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** Một chi nhánh (địa điểm làm việc) của công ty. HR quản lý chung cho cả công ty, không phân quyền theo chi nhánh. */
@Entity
@Table(name = "company_branch")
@Getter
@Setter
public class CompanyBranch {

    @Id
    private UUID id;

    @Column(name = "company_id", nullable = false, updatable = false)
    private UUID companyId;

    @Column(nullable = false)
    private String name;

    /** Tên đã strip() và toLowerCase(Locale.ROOT); dùng để bảo đảm tên duy nhất trong công ty không phân biệt hoa thường. */
    @Column(name = "name_lower", nullable = false)
    private String nameLower;

    @Column(nullable = false, length = 100)
    private String city;

    @Column(nullable = false)
    private String address;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private BranchStatus status = BranchStatus.ACTIVE;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    void onCreate() {
        if (id == null) {
            id = UUID.randomUUID();
        }
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
        nameLower = name.strip().toLowerCase(Locale.ROOT);
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
        nameLower = name.strip().toLowerCase(Locale.ROOT);
    }
}
