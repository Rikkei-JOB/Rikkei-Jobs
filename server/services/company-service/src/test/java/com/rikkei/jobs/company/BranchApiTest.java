package com.rikkei.jobs.company;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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
import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

class BranchApiTest extends CompanyApiTestSupport {

    private static final String BASE_URL = "/companies/me/branches";
    private static final ObjectMapper JSON = new ObjectMapper();

    private Company a;
    private Company b;
    private CompanyBranch branchOfB;

    @BeforeEach
    void setUp() {
        a = saveCompany("1111111111", CompanyStatus.ACTIVE);
        b = saveCompany("2222222222", CompanyStatus.ACTIVE);
        linkHr(HR1, a.getId());
        linkHr(HR2, b.getId());
        branchOfB = saveBranch(b.getId(), "Chi nhánh B", "Hồ Chí Minh", "123 Lê Lợi");
    }

    /** Token của HR1 nhưng claim companyId trỏ sang công ty B: controller/service phải bỏ qua claim này. */
    private String hr1Token() {
        return jwt.generateJwtToken(HR1, Role.HR, b.getId());
    }

    private CompanyBranch saveBranch(UUID companyId, String name, String city, String address) {
        CompanyBranch branch = new CompanyBranch();
        branch.setCompanyId(companyId);
        branch.setName(name);
        branch.setCity(city);
        branch.setAddress(address);
        branch.setStatus(BranchStatus.ACTIVE);
        return companyBranches.save(branch);
    }

    private ResultActions getBranches(String token) throws Exception {
        return mvc.perform(get(BASE_URL).header("Authorization", "Bearer " + token));
    }

    private ResultActions postBranch(String token, Map<String, Object> body) throws Exception {
        return mvc.perform(post(BASE_URL)
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(body)));
    }

    private ResultActions putBranch(String token, UUID id, Map<String, Object> body) throws Exception {
        return mvc.perform(put(BASE_URL + "/" + id)
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(body)));
    }

    private ResultActions patchBranchStatus(String token, UUID id, Map<String, Object> body) throws Exception {
        return mvc.perform(patch(BASE_URL + "/" + id + "/status")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(body)));
    }

    private UUID extractId(MvcResult result) throws Exception {
        String content = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        return UUID.fromString(JSON.readTree(content).get("id").asText());
    }

    @Test
    void listIsEmptyThenShowsCreated() throws Exception {
        getBranches(hr1Token())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$.length()").value(0));

        MvcResult created = postBranch(hr1Token(), Map.of(
                "name", "Trụ sở Hà Nội",
                "provinceCode", "HA_NOI",
                "address", "Tầng 21, Toà nhà Handico"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.name").value("Trụ sở Hà Nội"))
                .andExpect(jsonPath("$.provinceCode").value("HA_NOI"))
                .andExpect(jsonPath("$.city").value("Hà Nội"))
                .andExpect(jsonPath("$.address").value("Tầng 21, Toà nhà Handico"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andReturn();

        UUID id = extractId(created);

        getBranches(hr1Token())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(id.toString()))
                .andExpect(jsonPath("$[0].status").value("ACTIVE"));
    }

    @Test
    void createIgnoresCompanyIdAndStatusInBody() throws Exception {
        MvcResult created = postBranch(hr1Token(), Map.of(
                "companyId", b.getId().toString(),
                "status", "INACTIVE",
                "name", "Chi nhánh Đà Nẵng",
                "provinceCode", "DA_NANG",
                "address", "42 Bạch Đằng"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andReturn();

        UUID id = extractId(created);
        CompanyBranch saved = companyBranches.findById(id).orElseThrow();
        assertThat(saved.getCompanyId()).isEqualTo(a.getId());
        assertThat(saved.getStatus()).isEqualTo(BranchStatus.ACTIVE);
    }

    @Test
    void validationErrorsReportFields() throws Exception {
        postBranch(hr1Token(), Map.of())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.name").exists())
                .andExpect(jsonPath("$.errors.provinceCode").exists())
                .andExpect(jsonPath("$.errors.address").exists());

        postBranch(hr1Token(), Map.of(
                "name", "   ",
                "provinceCode", "HA_NOI",
                "address", "1 Phạm Hùng"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.name").exists());
    }

    @Test
    void fieldLengthBoundaries() throws Exception {
        String code50 = "C".repeat(50);
        String address255 = "a".repeat(255);

        // 50 ký tự là hợp lệ về độ dài nhưng không có trong danh mục, nên báo mã tỉnh không hợp lệ.
        postBranch(hr1Token(), Map.of(
                "name", "Chi nhánh mã tỉnh 50",
                "provinceCode", code50,
                "address", address255))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.provinceCode").value("Tỉnh/thành không hợp lệ"));

        postBranch(hr1Token(), Map.of(
                "name", "Chi nhánh mã tỉnh dài",
                "provinceCode", "C".repeat(51),
                "address", "1 Phạm Hùng"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.provinceCode").exists());

        postBranch(hr1Token(), Map.of(
                "name", "Chi nhánh địa chỉ 255",
                "provinceCode", "HA_NOI",
                "address", address255))
                .andExpect(status().isCreated());

        postBranch(hr1Token(), Map.of(
                "name", "Chi nhánh địa chỉ dài",
                "provinceCode", "HA_NOI",
                "address", "a".repeat(256)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.address").exists());
    }

    @Test
    void duplicateNameIs409() throws Exception {
        postBranch(hr1Token(), Map.of(
                "name", "Chi nhánh Cầu Giấy",
                "provinceCode", "HA_NOI",
                "address", "Dịch Vọng Hậu"))
                .andExpect(status().isCreated());

        postBranch(hr1Token(), Map.of(
                "name", "chi nhánh CẦU GIẤY",
                "provinceCode", "HA_NOI",
                "address", "Xuân Thuỷ"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    @Test
    void duplicateNameDifferentUnicodeFormIs409() throws Exception {
        String composed = Normalizer.normalize("Chi nhánh Đà Nẵng", Normalizer.Form.NFC);
        String decomposed = Normalizer.normalize(composed, Normalizer.Form.NFD);
        // Hai chuỗi hiển thị giống hệt nhau nhưng khác byte; sau chuẩn hoá NFC phải bị coi là trùng tên.
        assertThat(decomposed).isNotEqualTo(composed);

        postBranch(hr1Token(), Map.of("name", composed, "provinceCode", "DA_NANG", "address", "Số 1 Bạch Đằng"))
                .andExpect(status().isCreated());

        postBranch(hr1Token(), Map.of("name", decomposed, "provinceCode", "DA_NANG", "address", "Số 2 Bạch Đằng"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    @Test
    void updateChangesFields() throws Exception {
        CompanyBranch branch = saveBranch(a.getId(), "Chi nhánh cũ", "Hà Nội", "Địa chỉ cũ");

        putBranch(hr1Token(), branch.getId(), Map.of(
                "name", "Chi nhánh cũ",
                "provinceCode", "DA_NANG",
                "address", "99 Nguyễn Văn Linh"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(branch.getId().toString()))
                .andExpect(jsonPath("$.provinceCode").value("DA_NANG"))
                .andExpect(jsonPath("$.city").value("Đà Nẵng"))
                .andExpect(jsonPath("$.address").value("99 Nguyễn Văn Linh"));

        CompanyBranch updated = companyBranches.findById(branch.getId()).orElseThrow();
        assertThat(updated.getCity()).isEqualTo("Đà Nẵng");
        assertThat(updated.getAddress()).isEqualTo("99 Nguyễn Văn Linh");
    }

    @Test
    void otherCompanyBranchIs404() throws Exception {
        putBranch(hr1Token(), branchOfB.getId(), Map.of(
                "name", "Hack",
                "provinceCode", "HA_NOI",
                "address", "1 Đường Láng"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        patchBranchStatus(hr1Token(), branchOfB.getId(), Map.of("status", "INACTIVE"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        CompanyBranch unchanged = companyBranches.findById(branchOfB.getId()).orElseThrow();
        assertThat(unchanged.getName()).isEqualTo("Chi nhánh B");
        assertThat(unchanged.getCity()).isEqualTo("Hồ Chí Minh");
        assertThat(unchanged.getAddress()).isEqualTo("123 Lê Lợi");
        assertThat(unchanged.getStatus()).isEqualTo(BranchStatus.ACTIVE);
    }

    @Test
    void patchStatusToggles() throws Exception {
        CompanyBranch branch = saveBranch(a.getId(), "Chi nhánh 1", "Hà Nội", "1 Phạm Hùng");

        patchBranchStatus(hr1Token(), branch.getId(), Map.of("status", "INACTIVE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INACTIVE"));

        mvc.perform(get(BASE_URL)
                .param("status", "INACTIVE")
                .header("Authorization", "Bearer " + hr1Token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        patchBranchStatus(hr1Token(), branch.getId(), Map.of("status", "ACTIVE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        patchBranchStatus(hr1Token(), branch.getId(), Map.of("status", "FOO"))
                .andExpect(status().isBadRequest());

        patchBranchStatus(hr1Token(), branch.getId(), Map.of())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.status").exists());
    }

    @Test
    void rolesAndAuth() throws Exception {
        mvc.perform(get(BASE_URL))
                .andExpect(status().isUnauthorized());

        getBranches(token(Role.CANDIDATE))
                .andExpect(status().isForbidden());

        getBranches(token(Role.STAFF))
                .andExpect(status().isForbidden());
    }

    @Test
    void hrWithoutCompanyIs404() throws Exception {
        String unlinkedHrToken = token(UUID.randomUUID(), Role.HR);
        getBranches(unlinkedHrToken)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void lockedCompanyHrIs401AccountDisabled() throws Exception {
        a.setStatus(CompanyStatus.LOCKED);
        companies.save(a);

        getBranches(hr1Token())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"))
                .andExpect(jsonPath("$.message").value("Công ty của bạn đang bị khoá, liên hệ cán bộ tuyển dụng"));

        postBranch(hr1Token(), Map.of(
                "name", "Chi nhánh mới",
                "provinceCode", "HA_NOI",
                "address", "1 Phạm Hùng"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));
    }

    @Test
    void missingProvinceCodeIs400AndCreatesNothing() throws Exception {
        postBranch(hr1Token(), Map.of("name", "Chi nhánh cũ", "city", "Hà Nội", "address", "1 Phạm Hùng"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.provinceCode").exists());

        assertThat(companyBranches.findAll())
                .noneMatch(x -> a.getId().equals(x.getCompanyId()));
    }

    @Test
    void unknownOrWrongCaseProvinceCodeIs400() throws Exception {
        for (String code : new String[] {"XXX", "ha_noi", " HA_NOI"}) {
            postBranch(hr1Token(), Map.of("name", "Chi nhánh X", "provinceCode", code, "address", "1 Phạm Hùng"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                    .andExpect(jsonPath("$.errors.provinceCode").value("Tỉnh/thành không hợp lệ"));
        }
    }

    @Test
    void cityInBodyIsIgnored() throws Exception {
        postBranch(hr1Token(), Map.of(
                "name", "Chi nhánh bỏ qua city",
                "provinceCode", "HA_NOI",
                "city", "Nơi khác",
                "address", "1 Phạm Hùng"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.provinceCode").value("HA_NOI"))
                .andExpect(jsonPath("$.city").value("Hà Nội"));
    }

    @Test
    void legacyBranchWithoutProvinceReadableButUpdateNeedsProvince() throws Exception {
        CompanyBranch legacy = saveBranch(a.getId(), "Chi nhánh Bình Dương", "Bình Dương", "1 Đại lộ Bình Dương");

        getBranches(hr1Token())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id=='" + legacy.getId() + "')].provinceCode").value(
                        org.hamcrest.Matchers.contains((Object) null)))
                .andExpect(jsonPath("$[?(@.id=='" + legacy.getId() + "')].city").value(
                        org.hamcrest.Matchers.contains("Bình Dương")));

        putBranch(hr1Token(), legacy.getId(), Map.of("name", "Chi nhánh Bình Dương", "address", "1 Đại lộ Bình Dương"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.provinceCode").exists());

        putBranch(hr1Token(), legacy.getId(), Map.of(
                "name", "Chi nhánh Bình Dương",
                "provinceCode", "HO_CHI_MINH",
                "address", "1 Đại lộ Bình Dương"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.provinceCode").value("HO_CHI_MINH"))
                .andExpect(jsonPath("$.city").value("Hồ Chí Minh"));
    }

    @Test
    void updatingBranchProvinceDoesNotChangeSavedJobCity() throws Exception {
        CompanyBranch branch = saveBranch(a.getId(), "Chi nhánh JD", "Hà Nội", "Địa chỉ cũ");
        var job = saveJob(a.getId(), com.rikkei.jobs.company.entity.JobStatus.DRAFT);
        job.setBranchId(branch.getId());
        job.setCity("Hà Nội");
        jobs.save(job);

        putBranch(hr1Token(), branch.getId(), Map.of(
                "name", "Chi nhánh JD",
                "provinceCode", "DA_NANG",
                "address", "Địa chỉ mới"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.city").value("Đà Nẵng"));

        assertThat(jobs.findById(job.getId()).orElseThrow().getCity()).isEqualTo("Hà Nội");
    }
}
