package com.rikkei.jobs.company;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;

/** Kiểm thử {@code POST /companies/images/sign} khi chưa cấu hình thông tin Cloudinary (DN-01/DN-02). */
@TestPropertySource(properties = {
    "app.cloudinary.cloud-name=",
    "app.cloudinary.api-key=",
    "app.cloudinary.api-secret="
})
class CompanyImageSignUnconfiguredApiTest extends CompanyApiTestSupport {

    @Test
    void chuaCauHinh_bi503() throws Exception {
        Company c = saveCompany("0800000001", CompanyStatus.ACTIVE);
        linkHr(HR1, c.getId());

        mvc.perform(post("/companies/images/sign")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(HR1, Role.HR)))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("IMAGE_UPLOAD_NOT_CONFIGURED"));
    }
}
