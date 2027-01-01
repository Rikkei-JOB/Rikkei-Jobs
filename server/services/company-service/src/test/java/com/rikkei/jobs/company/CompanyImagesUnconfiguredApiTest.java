package com.rikkei.jobs.company;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;

/** Kiểm thử HR lưu thông tin công ty khi chưa cấu hình thông tin Cloudinary (DN-01 M2). */
@TestPropertySource(properties = {
    "app.cloudinary.cloud-name=",
    "app.cloudinary.api-key=",
    "app.cloudinary.api-secret="
})
class CompanyImagesUnconfiguredApiTest extends CompanyApiTestSupport {

    private static final String A = "https://res.cloudinary.com/demo/image/upload/v1/rikkei-jobs/intro/a.png";
    private static final ObjectMapper JSON = new ObjectMapper();

    private Company company;

    @BeforeEach
    void setUp() {
        company = saveCompany("0800000002", CompanyStatus.ACTIVE);
        company.setName("Công ty Rikkei");
        company = companies.save(company);
        linkHr(HR1, company.getId());
    }

    private static Map<String, Object> body(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    private ResultActions hrPutMe(Map<String, Object> payload) throws Exception {
        return mvc.perform(put("/companies/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(HR1, Role.HR))
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(payload)));
    }

    @Test
    void chuaCauHinh_khongGuiAnh_vanLuuDuoc() throws Exception {
        hrPutMe(body("name", "Tên mới"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Tên mới"))
                .andExpect(jsonPath("$.images", hasSize(0)));
    }

    @Test
    void chuaCauHinh_mangRong_vanLuuDuoc() throws Exception {
        hrPutMe(body("name", "Công ty Rikkei", "images", List.of()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.images", hasSize(0)));
    }

    @Test
    void chuaCauHinh_guiLaiAnhDaLuu_vanLuuDuoc() throws Exception {
        company.setImages(List.of(A));
        company = companies.save(company);

        hrPutMe(body("name", "Tên mới", "images", List.of(A)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Tên mới"))
                .andExpect(jsonPath("$.images", hasSize(1)))
                .andExpect(jsonPath("$.images[0]").value(A));

        assertThat(companies.findById(company.getId()).orElseThrow().getImages()).containsExactly(A);
    }

    @Test
    void chuaCauHinh_guiAnh_bi400() throws Exception {
        hrPutMe(body("name", "Tên mới", "images", List.of(A)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.images").value("Chưa cấu hình dịch vụ lưu ảnh nên chưa nhận được ảnh"));

        Company unchanged = companies.findById(company.getId()).orElseThrow();
        assertThat(unchanged.getName()).isEqualTo("Công ty Rikkei");
        assertThat(unchanged.getImages()).isEmpty();
    }
}
