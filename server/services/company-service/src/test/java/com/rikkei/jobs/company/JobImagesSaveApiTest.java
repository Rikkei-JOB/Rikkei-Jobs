package com.rikkei.jobs.company;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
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

/** Kiểm thử HR lưu ảnh JD qua {@code POST /jobs} và {@code PUT /jobs/{id}} (DN-02 M3). */
@TestPropertySource(properties = {
    "app.cloudinary.cloud-name=demo",
    "app.cloudinary.api-key=123456",
    "app.cloudinary.api-secret=test-secret"
})
class JobImagesSaveApiTest extends CompanyApiTestSupport {

    private static final String A = "https://res.cloudinary.com/demo/image/upload/v1/rikkei-jobs/intro/a.png";
    private static final String B = "https://res.cloudinary.com/demo/image/upload/v1/rikkei-jobs/intro/b.jpg";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final UUID JAVA = UUID.fromString("00000000-0000-0000-0001-000000000001");

    private Company company;

    @BeforeEach
    void setUp() {
        company = saveCompany("1111111111", CompanyStatus.ACTIVE);
        linkHr(HR1, company.getId());
        when(skillCatalog.skillIds(any())).thenReturn(Set.of(JAVA));
    }

    private static LocalDate today() {
        return LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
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

    /** Dữ liệu JD đầy đủ để gửi duyệt, truyền description tuỳ biến. */
    private static Map<String, Object> submittableBody(String description) {
        return body(
                "title", "Lập trình viên Java",
                "position", "Backend Developer",
                "level", "JUNIOR",
                "type", "FULLTIME",
                "quantity", 2,
                "provinceCodes", List.of("HA_NOI"),
                "workMode", "ONSITE",
                "salaryMin", 10_000_000L,
                "salaryMax", 20_000_000L,
                "description", description,
                "deadline", today().plusDays(10).toString(),
                "skills", List.of(body("skillId", JAVA.toString(), "required", true, "minScore", 60)));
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

    private static UUID extractId(ResultActions res) throws Exception {
        return UUID.fromString(JSON.readTree(res.andReturn().getResponse().getContentAsString()).get("id").asText());
    }

    @Test
    void postJob_luuAnhTheoThuTu() throws Exception {
        UUID id = extractId(postJob(body("title", "Backend Java", "images", List.of(B, A)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.images", hasSize(2)))
                .andExpect(jsonPath("$.images[0]").value(B))
                .andExpect(jsonPath("$.images[1]").value(A)));

        mvc.perform(get("/jobs/" + id).header(HttpHeaders.AUTHORIZATION, hr1()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.images", hasSize(2)))
                .andExpect(jsonPath("$.images[0]").value(B))
                .andExpect(jsonPath("$.images[1]").value(A));
    }

    @Test
    void postJob_khongGuiImages_mangRong() throws Exception {
        postJob(body("title", "Backend Java"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.images", hasSize(0)));
    }

    @Test
    void putJob_khongGuiImages_giuNguyen() throws Exception {
        UUID id = extractId(postJob(body("title", "JD cũ", "images", List.of(A)))
                .andExpect(status().isCreated()));

        putJob(id, body("title", "JD mới"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("JD mới"))
                .andExpect(jsonPath("$.images", hasSize(1)))
                .andExpect(jsonPath("$.images[0]").value(A));
    }

    @Test
    void putJob_mangRong_xoaHet() throws Exception {
        UUID id = extractId(postJob(body("title", "JD cũ", "images", List.of(A)))
                .andExpect(status().isCreated()));

        putJob(id, body("title", "JD cũ", "images", List.of()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.images", hasSize(0)));

        assertThat(jobs.findById(id).orElseThrow().getImages()).isEmpty();
    }

    @Test
    void putJob_thayThuTu() throws Exception {
        UUID id = extractId(postJob(body("title", "Backend Java", "images", List.of(A, B)))
                .andExpect(status().isCreated()));

        putJob(id, body("title", "Backend Java", "images", List.of(B, A)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.images", hasSize(2)))
                .andExpect(jsonPath("$.images[0]").value(B))
                .andExpect(jsonPath("$.images[1]").value(A));
    }

    @Test
    void putJob_jdDaDuyet_doiAnh_veChoDuyet() throws Exception {
        UUID id = extractId(postJob(submittableBody("<p>Mô tả</p>"))
                .andExpect(status().isCreated()));

        Job approved = jobs.findById(id).orElseThrow();
        approved.setStatus(JobStatus.APPROVED);
        jobs.save(approved);

        Map<String, Object> updatePayload = submittableBody("<p>Mô tả</p>");
        updatePayload.put("images", List.of(B));

        putJob(id, updatePayload)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.images", hasSize(1)))
                .andExpect(jsonPath("$.images[0]").value(B));

        mvc.perform(get("/public/jobs/" + id))
                .andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "https://evil.com/a.png",
        "https://res.cloudinary.com/other/image/upload/a.png",
        "https://res.cloudinary.com/demo/image/upload/../../other/image/upload/a.png"
    })
    void putJob_urlNgoaiCloud_bi400_khongGhiGi(String url) throws Exception {
        UUID id = extractId(postJob(body("title", "JD cũ", "images", List.of(A)))
                .andExpect(status().isCreated()));

        putJob(id, body("title", "JD mới", "images", List.of(url)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.images").value("Ảnh phải được tải lên qua chức năng thêm ảnh của hệ thống"));

        Job unchanged = jobs.findById(id).orElseThrow();
        assertThat(unchanged.getTitle()).isEqualTo("JD cũ");
        assertThat(unchanged.getImages()).containsExactly(A);
    }

    @Test
    void postJob_quaTamAnh_bi400() throws Exception {
        List<String> nineUrls = IntStream.range(0, 9)
                .mapToObj(i -> "https://res.cloudinary.com/demo/image/upload/v1/rikkei-jobs/intro/a" + i + ".png")
                .toList();
        long before = jobs.count();

        postJob(body("title", "Backend Java", "images", nineUrls))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.images").value("Tối đa 8 ảnh"));

        assertThat(jobs.count()).isEqualTo(before);
    }

    @Test
    void postJob_anhTrung_bi400() throws Exception {
        postJob(body("title", "Backend Java", "images", List.of(A, A)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.images").value("Ảnh bị trùng"));
    }

    @Test
    void putJob_phanTuNull_bi400() throws Exception {
        UUID id = extractId(postJob(body("title", "JD cũ", "images", List.of(A)))
                .andExpect(status().isCreated()));

        putJob(id, body("title", "JD cũ", "images", Arrays.asList((String) null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.images").value("Đường dẫn ảnh không được để trống"));
    }

    @Test
    void postJob_imagesKhongPhaiMang_bi400() throws Exception {
        postJob(body("title", "Backend Java", "images", "abc"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void hrCongTyKhac_khongSuaDuocAnh() throws Exception {
        UUID id = extractId(postJob(body("title", "JD công ty 1", "images", List.of(A)))
                .andExpect(status().isCreated()));

        Company otherCompany = saveCompany("2222222222", CompanyStatus.ACTIVE);
        linkHr(HR2, otherCompany.getId());

        mvc.perform(put("/jobs/" + id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(HR2, Role.HR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(body("title", "JD sửa trộm", "images", List.of(B)))))
                .andExpect(status().isNotFound());

        assertThat(jobs.findById(id).orElseThrow().getImages()).containsExactly(A);
    }
}
