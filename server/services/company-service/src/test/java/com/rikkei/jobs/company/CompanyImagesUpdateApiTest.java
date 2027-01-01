package com.rikkei.jobs.company;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;

/** Kiểm thử HR lưu ảnh giới thiệu công ty qua {@code PUT /companies/me} và {@code PUT /companies/{id}} (DN-01 M2). */
@TestPropertySource(properties = {
    "app.cloudinary.cloud-name=demo",
    "app.cloudinary.api-key=123456",
    "app.cloudinary.api-secret=test-secret"
})
class CompanyImagesUpdateApiTest extends CompanyApiTestSupport {

    private static final String A = "https://res.cloudinary.com/demo/image/upload/v1/rikkei-jobs/intro/a.png";
    private static final String B = "https://res.cloudinary.com/demo/image/upload/v1/rikkei-jobs/intro/b.jpg";
    private static final ObjectMapper JSON = new ObjectMapper();

    private Company company;

    @BeforeEach
    void setUp() {
        company = saveCompany("0300000041", CompanyStatus.ACTIVE);
        company.setName("Công ty Rikkei");
        company.setImages(List.of(A));
        company = companies.save(company);
        linkHr(HR1, company.getId());
    }

    private String hrAuth() {
        return "Bearer " + token(HR1, Role.HR);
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
                .header(HttpHeaders.AUTHORIZATION, hrAuth())
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(payload)));
    }

    private ResultActions hrPutById(UUID id, Map<String, Object> payload) throws Exception {
        return mvc.perform(put("/companies/" + id)
                .header(HttpHeaders.AUTHORIZATION, hrAuth())
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(payload)));
    }

    @Test
    void putMe_luuAnhTheoThuTu() throws Exception {
        hrPutMe(body("name", "Công ty Rikkei", "images", List.of(B, A)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.images", hasSize(2)))
                .andExpect(jsonPath("$.images[0]").value(B))
                .andExpect(jsonPath("$.images[1]").value(A));

        mvc.perform(get("/public/companies/" + company.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.images", hasSize(2)))
                .andExpect(jsonPath("$.images[0]").value(B))
                .andExpect(jsonPath("$.images[1]").value(A));
    }

    @Test
    void putMe_khongGuiImages_giuNguyen() throws Exception {
        hrPutMe(body("name", "Tên mới"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Tên mới"))
                .andExpect(jsonPath("$.images", hasSize(1)))
                .andExpect(jsonPath("$.images[0]").value(A));

        Company saved = companies.findById(company.getId()).orElseThrow();
        assertThat(saved.getName()).isEqualTo("Tên mới");
        assertThat(saved.getImages()).containsExactly(A);
    }

    @Test
    void putMe_mangRong_xoaHet() throws Exception {
        hrPutMe(body("name", "Công ty Rikkei", "images", List.of()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.images", hasSize(0)));

        assertThat(companies.findById(company.getId()).orElseThrow().getImages()).isEmpty();
    }

    @Test
    void putById_luuAnh() throws Exception {
        hrPutById(company.getId(), body("name", "Công ty Rikkei", "images", List.of(B)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.images", hasSize(1)))
                .andExpect(jsonPath("$.images[0]").value(B));

        assertThat(companies.findById(company.getId()).orElseThrow().getImages()).containsExactly(B);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "https://evil.com/a.png",
        "https://res.cloudinary.com/other/image/upload/a.png"
    })
    void putMe_urlNgoaiCloud_bi400(String url) throws Exception {
        hrPutMe(body("name", "Tên mới", "images", List.of(url)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.images").value("Ảnh phải được tải lên qua chức năng thêm ảnh của hệ thống"));

        Company unchanged = companies.findById(company.getId()).orElseThrow();
        assertThat(unchanged.getName()).isEqualTo("Công ty Rikkei");
        assertThat(unchanged.getImages()).containsExactly(A);
    }

    @Test
    void putMe_quaTamAnh_bi400() throws Exception {
        List<String> nineUrls = IntStream.range(0, 9)
                .mapToObj(i -> "https://res.cloudinary.com/demo/image/upload/v1/rikkei-jobs/intro/a" + i + ".png")
                .toList();

        hrPutMe(body("name", "Công ty Rikkei", "images", nineUrls))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.images").value("Tối đa 8 ảnh"));
    }

    @Test
    void putMe_phanTuNull_bi400() throws Exception {
        hrPutMe(body("name", "Công ty Rikkei", "images", Arrays.asList((String) null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.images").value("Đường dẫn ảnh không được để trống"));
    }

    @Test
    void putMe_imagesKhongPhaiMang_bi400() throws Exception {
        hrPutMe(body("name", "Công ty Rikkei", "images", "abc"))
                .andExpect(status().isBadRequest());
    }
}
