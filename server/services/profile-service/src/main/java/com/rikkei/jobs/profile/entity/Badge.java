package com.rikkei.jobs.profile.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Một loại huy hiệu (DG-03 M3); rule là JSON mô tả điều kiện cấp. */
@Entity
@Table(name = "badges")
@Getter
@Setter
@NoArgsConstructor
public class Badge {
    @Id
    private UUID id;

    @Column(nullable = false, length = 50, unique = true)
    private String code;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(length = 100)
    private String icon;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "rule", nullable = false)
    private String rule;
}
