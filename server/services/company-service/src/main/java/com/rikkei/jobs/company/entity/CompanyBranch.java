package com.rikkei.jobs.company.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.text.Normalizer;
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

    /** Khoá so trùng tên (duy nhất trong công ty, không phân biệt hoa thường và dạng Unicode); xem {@link #normalizeName}. */
    @Column(name = "name_lower", nullable = false)
    private String nameLower;

    @Column(nullable = false, length = 100)
    private String city;

    @Column(nullable = false)
    private String address;

    /** Mã tỉnh/thành theo danh mục provinces.json; null là chi nhánh cũ chưa xác định được tỉnh. */
    @Column(name = "province_code", length = 50)
    private String provinceCode;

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
        nameLower = normalizeName(name);
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
        nameLower = normalizeName(name);
    }

    /**
     * Chuẩn hoá tên thành khoá so trùng: strip, gộp Unicode về NFC (để tên dựng sẵn và tổ hợp coi là một),
     * rồi toLowerCase(ROOT). Dùng chung cho cả việc lưu ({@code nameLower}) và kiểm tra trùng ở service.
     */
    public static String normalizeName(String name) {
        return Normalizer.normalize(name.strip(), Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
    }
}
