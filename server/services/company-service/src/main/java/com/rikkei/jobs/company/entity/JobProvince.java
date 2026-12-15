package com.rikkei.jobs.company.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Tỉnh/thành mà một JD tuyển cho; province_code theo danh mục provinces.json, không có FK chéo schema. */
@Entity
@Table(name = "job_provinces")
@IdClass(JobProvinceId.class)
@Getter
@Setter
@NoArgsConstructor
public class JobProvince {

    @Id
    @Column(name = "job_id")
    private UUID jobId;

    @Id
    @Column(name = "province_code", length = 50)
    private String provinceCode;

    public JobProvince(UUID jobId, String provinceCode) {
        this.jobId = jobId;
        this.provinceCode = provinceCode;
    }
}
