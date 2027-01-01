package com.rikkei.jobs.company;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.entity.Job;
import com.rikkei.jobs.company.entity.JobStatus;
import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import com.rikkei.jobs.company.util.JobRules;
import java.time.Clock;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Kiểm tra API đọc ảnh JD cho HR và trang việc làm công khai (DN-02 M3). */
class JobImagesReadApiTest extends CompanyApiTestSupport {

    private static final String A = "https://res.cloudinary.com/demo/image/upload/v1/rikkei-jobs/intro/a.png";
    private static final String B = "https://res.cloudinary.com/demo/image/upload/v1/rikkei-jobs/intro/b.jpg";

    private Company company;

    @BeforeEach
    void seedCompany() {
        company = saveCompany("0300000051", CompanyStatus.ACTIVE);
        linkHr(HR1, company.getId());
    }

    private Job approved(String title, List<String> images) {
        Job job = saveJob(company.getId(), JobStatus.APPROVED);
        job.setTitle(title);
        job.setDeadline(JobRules.today(Clock.systemUTC()).plusDays(10));
        job.setImages(images);
        return jobs.save(job);
    }

    @Test
    void hrXemJdThayAnhDungThuTu() throws Exception {
        Job job = saveJob(company.getId(), JobStatus.DRAFT);
        job.setImages(List.of(B, A));
        jobs.save(job);

        mvc.perform(get("/jobs/" + job.getId()).header("Authorization", "Bearer " + token(HR1, Role.HR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.images", hasSize(2)))
                .andExpect(jsonPath("$.images[0]").value(B))
                .andExpect(jsonPath("$.images[1]").value(A));
    }

    @Test
    void jdChuaCoAnhTraMangRong() throws Exception {
        Job job = saveJob(company.getId(), JobStatus.DRAFT);

        mvc.perform(get("/jobs/" + job.getId()).header("Authorization", "Bearer " + token(HR1, Role.HR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.images", hasSize(0)));
    }

    @Test
    void chiTietJdCongKhaiCoAnh() throws Exception {
        Job job = approved("JD có ảnh", List.of(B, A));

        mvc.perform(get("/public/jobs/" + job.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.images", hasSize(2)))
                .andExpect(jsonPath("$.images[0]").value(B))
                .andExpect(jsonPath("$.images[1]").value(A))
                .andExpect(jsonPath("$.status").doesNotExist());
    }

    @Test
    void chiTietJdCongKhaiChuaCoAnhTraMangRong() throws Exception {
        Job job = approved("JD không ảnh", List.of());

        mvc.perform(get("/public/jobs/" + job.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.images", hasSize(0)));
    }

    @Test
    void anhNullTrongDuLieuBiBoQua() throws Exception {
        Job job = approved("JD dữ liệu sửa tay", Arrays.asList(null, A, null));
        company.setImages(Arrays.asList(B, null));
        companies.save(company);

        mvc.perform(get("/public/jobs/" + job.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.images", contains(A)));
        mvc.perform(get("/public/jobs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.id=='" + job.getId() + "')].coverImage", contains(A)));
        mvc.perform(get("/public/companies/" + company.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.images", contains(B)));
        mvc.perform(get("/jobs/" + job.getId()).header("Authorization", "Bearer " + token(HR1, Role.HR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.images", contains(A)));
        mvc.perform(get("/companies/me").header("Authorization", "Bearer " + token(HR1, Role.HR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.images", contains(B)));
    }

    @Test
    void danhSachJdCongKhaiCoAnhDaiDien() throws Exception {
        Job coAnh = approved("JD có ảnh", List.of(B, A));
        Job khongAnh = approved("JD không ảnh", List.of());

        mvc.perform(get("/public/jobs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.id=='" + coAnh.getId() + "')].coverImage", contains(B)))
                .andExpect(jsonPath("$.items[?(@.id=='" + khongAnh.getId() + "')].coverImage", contains(nullValue())))
                .andExpect(jsonPath("$.items[0].images").doesNotExist());
    }
}
