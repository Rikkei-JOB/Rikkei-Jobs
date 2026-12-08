package com.rikkei.jobs.company;

import static org.assertj.core.api.Assertions.assertThat;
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
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** Kiểm thử lưu JD (tạo, sửa, đọc) gắn chi nhánh công ty và chụp địa điểm city/address. */
class JobBranchSaveApiTest extends CompanyApiTestSupport {

    private static final ObjectMapper JSON = new ObjectMapper();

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
        b1 = saveBranch(b.getId(), "Chi nhánh Công ty B", "Hồ Chí Minh", "Số 10 Nguyễn Huệ, Quận 1", BranchStatus.ACTIVE);
        when(skillCatalog.skillIds(any())).thenReturn(Set.of());
    }

    @Test
    void createWithBranchSnapshotsCityAndAddress() throws Exception {
        String id = JSON.readTree(postJob(hr1(), body(
                        "title", "Lập trình viên Java",
                        "branchId", a1.getId().toString(),
                        "city", "Sai",
                        "address", "Sai"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.city").value(a1.getCity()))
                .andExpect(jsonPath("$.address").value(a1.getAddress()))
                .andExpect(jsonPath("$.branchId").value(a1.getId().toString()))
                .andExpect(jsonPath("$.branchName").value(a1.getName()))
                .andReturn().getResponse().getContentAsString()).get("id").asText();

        Job saved = jobs.findById(UUID.fromString(id)).orElseThrow();
        assertThat(saved.getBranchId()).isEqualTo(a1.getId());
        assertThat(saved.getCity()).isEqualTo(a1.getCity());
        assertThat(saved.getAddress()).isEqualTo(a1.getAddress());
    }

    @Test
    void createWithoutBranchKeepsBodyCityAndAddress() throws Exception {
        postJob(hr1(), body(
                        "title", "Lập trình viên Java",
                        "city", "Hải Phòng",
                        "address", "Số 5 Lạch Tray"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.city").value("Hải Phòng"))
                .andExpect(jsonPath("$.address").value("Số 5 Lạch Tray"))
                .andExpect(jsonPath("$.branchId").value(nullValue()))
                .andExpect(jsonPath("$.branchName").value(nullValue()));
    }

    @Test
    void otherCompanyOrUnknownBranchIs404() throws Exception {
        postJob(hr1(), body("title", "Lập trình viên Java", "branchId", b1.getId().toString()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("Không tìm thấy chi nhánh"));

        postJob(hr1(), body("title", "Lập trình viên Java", "branchId", UUID.randomUUID().toString()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("Không tìm thấy chi nhánh"));

        assertThat(jobs.count()).isZero();
    }

    @Test
    void inactiveBranchIsRejectedOnCreate() throws Exception {
        CompanyBranch inactive = saveBranch(a.getId(), "Chi nhánh cũ", "Huế", "Số 9 Lê Lợi", BranchStatus.INACTIVE);

        postJob(hr1(), body("title", "Lập trình viên Java", "branchId", inactive.getId().toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.branchId")
                        .value("Chi nhánh đã ngừng hoạt động, vui lòng chọn chi nhánh khác"));

        assertThat(jobs.count()).isZero();
    }

    @Test
    void branchIdMustBeUuid() throws Exception {
        postJob(hr1(), body("title", "Lập trình viên Java", "branchId", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        assertThat(jobs.count()).isZero();
    }

    @Test
    void updateChangesBranchAndResnapshots() throws Exception {
        UUID jobId = createDraftWithBranch(a1);

        putJob(hr1(), jobId, body(
                        "title", "Lập trình viên Java",
                        "branchId", a2.getId().toString(),
                        "city", "Sai",
                        "address", "Sai"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.branchId").value(a2.getId().toString()))
                .andExpect(jsonPath("$.branchName").value(a2.getName()))
                .andExpect(jsonPath("$.city").value(a2.getCity()))
                .andExpect(jsonPath("$.address").value(a2.getAddress()));

        Job saved = jobs.findById(jobId).orElseThrow();
        assertThat(saved.getBranchId()).isEqualTo(a2.getId());
        assertThat(saved.getCity()).isEqualTo(a2.getCity());
        assertThat(saved.getAddress()).isEqualTo(a2.getAddress());
    }

    @Test
    void updateWithoutBranchIdClearsBranch() throws Exception {
        UUID jobId = createDraftWithBranch(a1);

        putJob(hr1(), jobId, body(
                        "title", "Lập trình viên Java",
                        "city", "Cần Thơ",
                        "address", "Số 12 Hòa Bình"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.branchId").value(nullValue()))
                .andExpect(jsonPath("$.branchName").value(nullValue()))
                .andExpect(jsonPath("$.city").value("Cần Thơ"))
                .andExpect(jsonPath("$.address").value("Số 12 Hòa Bình"));

        Job saved = jobs.findById(jobId).orElseThrow();
        assertThat(saved.getBranchId()).isNull();
        assertThat(saved.getCity()).isEqualTo("Cần Thơ");
        assertThat(saved.getAddress()).isEqualTo("Số 12 Hòa Bình");
    }

    @Test
    void keepingNowInactiveBranchOnSaveIsAllowed() throws Exception {
        UUID jobId = createDraftWithBranch(a1);

        a1.setStatus(BranchStatus.INACTIVE);
        companyBranches.save(a1);

        putJob(hr1(), jobId, body(
                        "title", "Cập nhật tiêu đề nháp",
                        "branchId", a1.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Cập nhật tiêu đề nháp"))
                .andExpect(jsonPath("$.branchId").value(a1.getId().toString()))
                .andExpect(jsonPath("$.city").value(a1.getCity()))
                .andExpect(jsonPath("$.address").value(a1.getAddress()));

        CompanyBranch otherInactive = saveBranch(
                a.getId(), "Chi nhánh ngừng khác", "Huế", "Số 2 Hùng Vương", BranchStatus.INACTIVE);

        putJob(hr1(), jobId, body(
                        "title", "Đổi sang chi nhánh ngừng khác",
                        "branchId", otherInactive.getId().toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.branchId")
                        .value("Chi nhánh đã ngừng hoạt động, vui lòng chọn chi nhánh khác"));

        assertThat(jobs.findById(jobId).orElseThrow().getBranchId()).isEqualTo(a1.getId());
    }

    @Test
    void editingBranchDoesNotChangeExistingJob() throws Exception {
        UUID jobId = createDraftWithBranch(a1);

        a1.setCity("Hồ Chí Minh");
        companyBranches.save(a1);

        getJob(hr1(), jobId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.city").value("Hà Nội"))
                .andExpect(jsonPath("$.address").value("Số 1 Duy Tân, Cầu Giấy"));
    }

    @Test
    void savingWithSameBranchKeepsSnapshot() throws Exception {
        UUID jobId = createDraftWithBranch(a1);

        // Chi nhánh đổi địa điểm sau khi JD đã chụp.
        a1.setCity("Hồ Chí Minh");
        a1.setAddress("Số 99 Lê Lợi, Quận 1");
        companyBranches.save(a1);

        // Lưu JD mà giữ nguyên chi nhánh: địa điểm đã chụp không đổi theo chi nhánh.
        putJob(hr1(), jobId, body(
                        "title", "Giữ nguyên chi nhánh, chỉ sửa tiêu đề",
                        "branchId", a1.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.branchId").value(a1.getId().toString()))
                .andExpect(jsonPath("$.city").value("Hà Nội"))
                .andExpect(jsonPath("$.address").value("Số 1 Duy Tân, Cầu Giấy"));

        Job saved = jobs.findById(jobId).orElseThrow();
        assertThat(saved.getCity()).isEqualTo("Hà Nội");
        assertThat(saved.getAddress()).isEqualTo("Số 1 Duy Tân, Cầu Giấy");
    }

    @Test
    void getShowsBranchName() throws Exception {
        UUID jobId = createDraftWithBranch(a1);

        getJob(hr1(), jobId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.branchId").value(a1.getId().toString()))
                .andExpect(jsonPath("$.branchName").value(a1.getName()));
    }

    // ---- tiện ích ----

    private String hr1() {
        return "Bearer " + token(HR1, Role.HR);
    }

    private UUID createDraftWithBranch(CompanyBranch branch) throws Exception {
        String id = JSON.readTree(postJob(hr1(), body(
                        "title", "Lập trình viên Java",
                        "branchId", branch.getId().toString()))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("id").asText();
        return UUID.fromString(id);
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
