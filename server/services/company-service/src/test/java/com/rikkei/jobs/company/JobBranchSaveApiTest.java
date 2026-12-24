package com.rikkei.jobs.company;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.company.entity.BranchStatus;
import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyBranch;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.entity.Job;
import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** Kiểm thử lưu JD (tạo, sửa, đọc) theo danh sách tỉnh/thành; chi nhánh JD cũ chỉ đọc và bị gỡ khi lệch tỉnh. */
class JobBranchSaveApiTest extends CompanyApiTestSupport {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired private com.rikkei.jobs.company.service.ProvinceService provinceService;

    private Company a;
    private Company b;
    private CompanyBranch a1;
    private CompanyBranch a2;
    private CompanyBranch b1;

    @BeforeEach
    void setUp() {
        a = saveCompany("1111111111", CompanyStatus.ACTIVE);
        b = saveCompany("2222222222", CompanyStatus.ACTIVE);
        linkHr(HR1, a.getId());
        a1 = saveBranch(a.getId(), "Chi nhánh Hà Nội", "Hà Nội", "Số 1 Duy Tân, Cầu Giấy", BranchStatus.ACTIVE);
        a2 = saveBranch(a.getId(), "Chi nhánh Đà Nẵng", "Đà Nẵng", "Số 28 Nguyễn Tri Phương", BranchStatus.ACTIVE);
        a1.setProvinceCode("HA_NOI");
        companyBranches.save(a1);
        a2.setProvinceCode("DA_NANG");
        companyBranches.save(a2);
        b1 = saveBranch(b.getId(), "Chi nhánh Công ty B", "Hồ Chí Minh", "Số 10 Nguyễn Huệ, Quận 1", BranchStatus.ACTIVE);
        when(skillCatalog.skillIds(any())).thenReturn(Set.of());
    }

    @Test
    void createWithProvincesStoresCatalogOrderAndJoinsCity() throws Exception {
        String id = JSON.readTree(postJob(hr1(), body(
                        "title", "Lập trình viên Java",
                        "provinceCodes", List.of("HA_NOI", "DA_NANG")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.provinces", hasSize(2)))
                .andExpect(jsonPath("$.provinces[0].code").value("HA_NOI"))
                .andExpect(jsonPath("$.provinces[0].name").value("Hà Nội"))
                .andExpect(jsonPath("$.provinces[1].code").value("DA_NANG"))
                .andExpect(jsonPath("$.city").value("Hà Nội, Đà Nẵng"))
                .andExpect(jsonPath("$.address").value(nullValue()))
                .andExpect(jsonPath("$.branchId").value(nullValue()))
                .andReturn().getResponse().getContentAsString()).get("id").asText();

        getJob(hr1(), UUID.fromString(id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.provinces[0].code").value("HA_NOI"))
                .andExpect(jsonPath("$.provinces[1].code").value("DA_NANG"))
                .andExpect(jsonPath("$.city").value("Hà Nội, Đà Nẵng"));
        assertThat(codesOf(UUID.fromString(id))).containsExactlyInAnyOrder("HA_NOI", "DA_NANG");
    }

    @Test
    void duplicateAndUnorderedCodesAreNormalized() throws Exception {
        postJob(hr1(), body("title", "Lập trình viên Java", "provinceCodes", List.of("DA_NANG", "HA_NOI", "HA_NOI")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.provinces", hasSize(2)))
                .andExpect(jsonPath("$.provinces[0].code").value("HA_NOI"))
                .andExpect(jsonPath("$.provinces[1].code").value("DA_NANG"))
                .andExpect(jsonPath("$.city").value("Hà Nội, Đà Nẵng"));
    }

    @Test
    void unknownOrWrongCaseCodeIs400AndChangesNothing() throws Exception {
        for (String bad : List.of("XXX", "ha_noi")) {
            postJob(hr1(), body("title", "Lập trình viên Java", "provinceCodes", List.of("HA_NOI", bad)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                    .andExpect(jsonPath("$.errors.provinceCodes").value("Tỉnh/thành không hợp lệ"));
        }
        assertThat(jobs.count()).isZero();

        UUID jobId = createDraft(List.of("HA_NOI"));
        putJob(hr1(), jobId, body("title", "Đổi tiêu đề", "provinceCodes", List.of("DA_NANG", "XXX")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.provinceCodes").value("Tỉnh/thành không hợp lệ"));
        assertThat(codesOf(jobId)).containsExactly("HA_NOI");
        assertThat(jobs.findById(jobId).orElseThrow().getTitle()).isEqualTo("Lập trình viên Java");
    }

    @Test
    void draftWithoutProvincesIsAllowed() throws Exception {
        UUID jobId = createDraft(null);
        getJob(hr1(), jobId)
                .andExpect(jsonPath("$.provinces", hasSize(0)))
                .andExpect(jsonPath("$.city").value(nullValue()));

        putJob(hr1(), jobId, body("title", "Vẫn nháp", "provinceCodes", List.of()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.provinces", hasSize(0)))
                .andExpect(jsonPath("$.city").value(nullValue()));
    }

    @Test
    void all34ProvincesFitInCityColumn() throws Exception {
        List<String> all = provinceService.list().stream().map(p -> p.code()).toList();
        assertThat(all).hasSize(34);

        UUID jobId = createDraft(all);
        getJob(hr1(), jobId).andExpect(jsonPath("$.provinces", hasSize(34)));
        assertThat(codesOf(jobId)).hasSize(34);
        assertThat(jobs.findById(jobId).orElseThrow().getCity()).startsWith("Hà Nội, ").hasSizeLessThan(600);
    }

    @Test
    void replacingProvincesReplacesWholeSet() throws Exception {
        UUID jobId = createDraft(List.of("HA_NOI", "DA_NANG"));

        putJob(hr1(), jobId, body("title", "Lập trình viên Java", "provinceCodes", List.of("DA_NANG", "HO_CHI_MINH")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.city").value("Hồ Chí Minh, Đà Nẵng"));
        assertThat(codesOf(jobId)).containsExactlyInAnyOrder("DA_NANG", "HO_CHI_MINH");

        // Giữ nguyên một tỉnh cũ, thêm tỉnh mới: không đụng khoá trùng.
        putJob(hr1(), jobId, body("title", "Lập trình viên Java", "provinceCodes", List.of("DA_NANG")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.provinces", hasSize(1)));
        assertThat(codesOf(jobId)).containsExactly("DA_NANG");
    }

    @Test
    void legacyBodyFieldsAreIgnored() throws Exception {
        UUID jobId = createDraftWithBranch(a1, "Số 1 Duy Tân, Cầu Giấy");

        putJob(hr1(), jobId, body(
                        "title", "Lập trình viên Java",
                        "provinceCodes", List.of("HA_NOI", "DA_NANG"),
                        "city", "Sai",
                        "address", "Sai",
                        "branchId", a2.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.city").value("Hà Nội, Đà Nẵng"))
                .andExpect(jsonPath("$.address").value("Số 1 Duy Tân, Cầu Giấy"))
                .andExpect(jsonPath("$.branchId").value(a1.getId().toString()));

        Job saved = jobs.findById(jobId).orElseThrow();
        assertThat(saved.getAddress()).isEqualTo("Số 1 Duy Tân, Cầu Giấy");
        assertThat(saved.getBranchId()).isEqualTo(a1.getId());

        postJob(hr1(), body("title", "JD mới", "city", "Sai", "address", "Sai", "branchId", a1.getId().toString()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.city").value(nullValue()))
                .andExpect(jsonPath("$.address").value(nullValue()))
                .andExpect(jsonPath("$.branchId").value(nullValue()));
    }

    @Test
    void branchIsDetachedWhenItsProvinceLeavesTheSet() throws Exception {
        UUID jobId = createDraftWithBranch(a1, null);

        putJob(hr1(), jobId, body("title", "Lập trình viên Java", "provinceCodes", List.of("HA_NOI", "DA_NANG")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.branchId").value(a1.getId().toString()));
        assertThat(jobs.findById(jobId).orElseThrow().getBranchId()).isEqualTo(a1.getId());

        putJob(hr1(), jobId, body("title", "Lập trình viên Java", "provinceCodes", List.of("DA_NANG")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.branchId").value(nullValue()))
                .andExpect(jsonPath("$.branchName").value(nullValue()));
        assertThat(jobs.findById(jobId).orElseThrow().getBranchId()).isNull();
    }

    @Test
    void branchWithoutProvinceCodeIsAlwaysKept() throws Exception {
        CompanyBranch legacy = saveBranch(a.getId(), "Chi nhánh cũ", "Huế", "Số 9 Lê Lợi", BranchStatus.ACTIVE);
        legacy.setProvinceCode(null);
        companyBranches.save(legacy);
        UUID jobId = createDraftWithBranch(legacy, null);

        putJob(hr1(), jobId, body("title", "Lập trình viên Java", "provinceCodes", List.of("DA_NANG")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.branchId").value(legacy.getId().toString()));
        putJob(hr1(), jobId, body("title", "Lập trình viên Java"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.branchId").value(legacy.getId().toString()));
    }

    @Test
    void editingProvincesDoesNotTouchOtherJobs() throws Exception {
        UUID first = createDraftWithBranch(a1, "Số 1 Duy Tân, Cầu Giấy");
        UUID other = createDraft(List.of("HA_NOI"));

        putJob(hr1(), first, body("title", "Lập trình viên Java", "provinceCodes", List.of("DA_NANG")))
                .andExpect(status().isOk());

        getJob(hr1(), other)
                .andExpect(jsonPath("$.city").value("Hà Nội"))
                .andExpect(jsonPath("$.provinces", hasSize(1)));
        assertThat(codesOf(other)).containsExactly("HA_NOI");
    }

    @Test
    void otherCompanyJobIs404() throws Exception {
        Job foreign = saveJob(b.getId(), com.rikkei.jobs.company.entity.JobStatus.DRAFT);

        putJob(hr1(), foreign.getId(), body("title", "Sửa trộm", "provinceCodes", List.of("HA_NOI")))
                .andExpect(status().isNotFound());
        assertThat(codesOf(foreign.getId())).isEmpty();
    }

    @Test
    void getShowsBranchNameOfLegacyJob() throws Exception {
        UUID jobId = createDraftWithBranch(a1, null);

        getJob(hr1(), jobId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.branchId").value(a1.getId().toString()))
                .andExpect(jsonPath("$.branchName").value(a1.getName()));
    }

    // ---- tiện ích ----

    private String hr1() {
        return "Bearer " + token(HR1, Role.HR);
    }

    private UUID createDraft(List<String> codes) throws Exception {
        Map<String, Object> req = body("title", "Lập trình viên Java");
        if (codes != null) {
            req.put("provinceCodes", codes);
        }
        String id = JSON.readTree(postJob(hr1(), req)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("id").asText();
        return UUID.fromString(id);
    }

    /** Dựng JD cũ đã gắn chi nhánh bằng entity (request không còn nhận branchId), kèm tỉnh của chi nhánh. */
    private UUID createDraftWithBranch(CompanyBranch branch, String address) {
        Job job = saveJob(a.getId(), com.rikkei.jobs.company.entity.JobStatus.DRAFT);
        job.setBranchId(branch.getId());
        job.setAddress(address);
        job.setCity(branch.getCity());
        jobs.save(job);
        if (branch.getProvinceCode() != null) {
            saveJobProvinces(job.getId(), branch.getProvinceCode());
        }
        return job.getId();
    }

    private List<String> codesOf(UUID jobId) {
        return jobProvinces.findByJobId(jobId).stream().map(p -> p.getProvinceCode()).toList();
    }

    private static Map<String, Object> body(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    private ResultActions postJob(String auth, Object body) throws Exception {
        return mvc.perform(post("/jobs").header("Authorization", auth)
                .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body)));
    }

    private ResultActions putJob(String auth, UUID id, Object body) throws Exception {
        return mvc.perform(put("/jobs/" + id).header("Authorization", auth)
                .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body)));
    }

    private ResultActions getJob(String auth, UUID id) throws Exception {
        return mvc.perform(get("/jobs/" + id).header("Authorization", auth));
    }
}
