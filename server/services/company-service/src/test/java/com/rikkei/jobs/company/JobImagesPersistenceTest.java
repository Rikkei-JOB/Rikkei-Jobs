package com.rikkei.jobs.company;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.entity.Job;
import com.rikkei.jobs.company.entity.JobStatus;
import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** DN-02: cột images (jsonb) của jobs trên H2. */
class JobImagesPersistenceTest extends CompanyApiTestSupport {

    private static final String A = "https://res.cloudinary.com/demo/image/upload/v1/rikkei-jobs/jobs/a.png";
    private static final String B = "https://res.cloudinary.com/demo/image/upload/v1/rikkei-jobs/jobs/b.jpg";

    @Test
    void dongChenBangSqlThoKhongCoCotImages_docRaMangRong() {
        Company c = saveCompany("0300000042", CompanyStatus.ACTIVE);
        UUID id = UUID.randomUUID();
        jdbc.update("insert into company.jobs (id, company_id, title, created_by) values (?, ?, ?, ?)",
                id, c.getId(), "JD SQL thô", UUID.randomUUID());
        assertThat(jobs.findById(id).orElseThrow().getImages()).isEmpty();
    }

    @Test
    void jdMoiMacDinhMangRong() {
        Job j = saveJob(saveCompany("0300000044", CompanyStatus.ACTIVE).getId(), JobStatus.DRAFT);
        assertThat(jobs.findById(j.getId()).orElseThrow().getImages()).isEmpty();
    }

    @Test
    void luuVaDocLaiDungThuTu() {
        Job j = saveJob(saveCompany("0300000043", CompanyStatus.ACTIVE).getId(), JobStatus.DRAFT);
        j.setImages(List.of(B, A));
        jobs.save(j);
        assertThat(jobs.findById(j.getId()).orElseThrow().getImages()).containsExactly(B, A);
    }
}
