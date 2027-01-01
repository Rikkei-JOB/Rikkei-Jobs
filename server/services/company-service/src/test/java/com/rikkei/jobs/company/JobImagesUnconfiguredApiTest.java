package com.rikkei.jobs.company;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.entity.Job;
import com.rikkei.jobs.company.entity.JobStatus;
import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;

/** Kiểm thử HR lưu JD khi chưa cấu hình thông tin Cloudinary (DN-02 M3). */
@TestPropertySource(properties = {
    "app.cloudinary.cloud-name=",
    "app.cloudinary.api-key=",
    "app.cloudinary.api-secret="
})
class JobImagesUnconfiguredApiTest extends CompanyApiTestSupport {

    private static final String A = "https://res.cloudinary.com/demo/image/upload/v1/rikkei-jobs/intro/a.png";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final UUID JAVA = UUID.fromString("00000000-0000-0000-0001-000000000001");

    private Company company;

    @BeforeEach
    void setUp() {
        company = saveCompany("1111111111", CompanyStatus.ACTIVE);
        linkHr(HR1, company.getId());
        when(skillCatalog.skillIds(any())).thenReturn(Set.of(JAVA));
    }

    private String hr1() {
        return "Bearer " + token(HR1, Role.HR);
    }

    private static Map<String, Object> body(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    private ResultActions postJob(Object payload) throws Exception {
        return mvc.perform(post("/jobs")
                .header(HttpHeaders.AUTHORIZATION, hr1())
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(payload)));
    }

    private ResultActions putJob(UUID id, Object payload) throws Exception {
        return mvc.perform(put("/jobs/" + id)
                .header(HttpHeaders.AUTHORIZATION, hr1())
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(payload)));
    }

    @Test
    void chuaCauHinh_taoKhongAnh_vanLuuDuoc() throws Exception {
        postJob(body("title", "Backend Java"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.images", hasSize(0)));
    }

    @Test
    void chuaCauHinh_suaKhongGuiAnh_vanLuuDuoc() throws Exception {
        UUID id = UUID.fromString(JSON.readTree(postJob(body("title", "JD cũ"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("id").asText());

        putJob(id, body("title", "JD mới"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("JD mới"))
                .andExpect(jsonPath("$.images", hasSize(0)));
    }

    @Test
    void chuaCauHinh_mangRong_vanLuuDuoc() throws Exception {
        postJob(body("title", "Backend Java", "images", List.of()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.images", hasSize(0)));
    }

    @Test
    void chuaCauHinh_guiLaiAnhDaLuu_vanLuuDuoc() throws Exception {
        Job job = saveJob(company.getId(), JobStatus.DRAFT);
        job.setImages(List.of(A));
        jobs.save(job);

        putJob(job.getId(), body("title", "JD mới", "images", List.of(A)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("JD mới"))
                .andExpect(jsonPath("$.images", hasSize(1)))
                .andExpect(jsonPath("$.images[0]").value(A));
    }

    @Test
    void chuaCauHinh_guiAnh_bi400() throws Exception {
        postJob(body("title", "Backend Java", "images", List.of(A)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.images").value("Chưa cấu hình dịch vụ lưu ảnh nên chưa nhận được ảnh"));
    }
}
