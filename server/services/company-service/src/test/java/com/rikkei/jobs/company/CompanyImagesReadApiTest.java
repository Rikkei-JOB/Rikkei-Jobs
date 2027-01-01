package com.rikkei.jobs.company;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Kiểm tra API đọc ảnh giới thiệu công ty cho HR và trang công ty công khai (DN-01 M2). */
class CompanyImagesReadApiTest extends CompanyApiTestSupport {

    private static final String A = "https://res.cloudinary.com/demo/image/upload/v1/rikkei-jobs/intro/a.png";
    private static final String B = "https://res.cloudinary.com/demo/image/upload/v1/rikkei-jobs/intro/b.jpg";

    @Test
    void hrXemCongTyCuaMinhThayAnhDungThuTu() throws Exception {
        Company c = saveCompany("0300000021", CompanyStatus.ACTIVE);
        c.setImages(List.of(B, A));
        companies.save(c);
        linkHr(HR1, c.getId());

        mvc.perform(get("/companies/me").header("Authorization", "Bearer " + token(HR1, Role.HR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.images", hasSize(2)))
                .andExpect(jsonPath("$.images[0]").value(B))
                .andExpect(jsonPath("$.images[1]").value(A));
    }

    @Test
    void congTyChuaCoAnhTraMangRong() throws Exception {
        Company c = saveCompany("0300000022", CompanyStatus.ACTIVE);
        linkHr(HR1, c.getId());

        mvc.perform(get("/companies/me").header("Authorization", "Bearer " + token(HR1, Role.HR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.images", hasSize(0)));
    }

    @Test
    void trangCongTyCongKhaiCoAnh() throws Exception {
        Company c = saveCompany("0300000031", CompanyStatus.ACTIVE);
        c.setImages(List.of(B, A));
        companies.save(c);

        mvc.perform(get("/public/companies/" + c.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.images", hasSize(2)))
                .andExpect(jsonPath("$.images[0]").value(B))
                .andExpect(jsonPath("$.images[1]").value(A))
                .andExpect(jsonPath("$.taxCode").doesNotExist());
    }

    @Test
    void trangCongTyCongKhaiChuaCoAnhTraMangRong() throws Exception {
        Company c = saveCompany("0300000032", CompanyStatus.ACTIVE);

        mvc.perform(get("/public/companies/" + c.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.images", hasSize(0)));
    }

    @Test
    void danhSachCongTyCongKhaiKhongCoAnh() throws Exception {
        Company c = saveCompany("0300000033", CompanyStatus.ACTIVE);
        c.setImages(List.of(B, A));
        companies.save(c);

        mvc.perform(get("/public/companies"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].images").doesNotExist());
    }
}
