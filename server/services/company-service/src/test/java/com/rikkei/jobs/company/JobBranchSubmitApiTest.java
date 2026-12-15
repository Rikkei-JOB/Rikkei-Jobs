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
import com.rikkei.jobs.company.entity.JobLevel;
import com.rikkei.jobs.company.entity.JobSkill;
import com.rikkei.jobs.company.entity.JobStatus;
import com.rikkei.jobs.company.entity.JobType;
import com.rikkei.jobs.company.entity.WorkMode;
import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** Kiểm thử ràng buộc tỉnh/thành (không còn chi nhánh) khi gửi duyệt JD, sửa JD đã duyệt và luồng cán bộ duyệt JD. */
class JobBranchSubmitApiTest extends CompanyApiTestSupport {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final UUID JAVA = UUID.fromString("00000000-0000-0000-0001-000000000001");
    private static final UUID SQL = UUID.fromString("00000000-0000-0000-0001-000000000003");
    private static final UUID STAFF = UUID.fromString("00000000-0000-0000-0009-000000000001");

    private Company a;

    @BeforeEach
    void setUp() {
        a = saveCompany("1111111111", CompanyStatus.ACTIVE);
        linkHr(HR1, a.getId());
        when(skillCatalog.skillIds(any())).thenReturn(Set.of(JAVA, SQL));
    }

    @Test
    void submitWithProvinceIsOkWithoutAnyBranch() throws Exception {
        Job job = eligibleJob(JobStatus.DRAFT, null, "HA_NOI");

        submitJob(job.getId())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.provinces[0].code").value("HA_NOI"))
                .andExpect(jsonPath("$.branchId").value(nullValue()))
                .andExpect(jsonPath("$.branchName").value(nullValue()));

        assertThat(reload(job).getStatus()).isEqualTo(JobStatus.PENDING);
    }

    @Test
    void submitWithoutProvinceIs400EvenWhenCityIsSet() throws Exception {
        Job job = eligibleJob(JobStatus.DRAFT, null);

        submitJob(job.getId())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.provinceCodes").value("Vui lòng chọn ít nhất một tỉnh/thành"));

        assertThat(reload(job).getStatus()).isEqualTo(JobStatus.DRAFT);
    }

    @Test
    void activeBranchesOfCompanyNoLongerRequireBranchOnSubmit() throws Exception {
        saveBranch(a.getId(), "Chi nhánh Hà Nội", "Hà Nội", "Số 1 Duy Tân", BranchStatus.ACTIVE);
        Job job = eligibleJob(JobStatus.DRAFT, null, "DA_NANG");

        submitJob(job.getId())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void submitWithNowInactiveLegacyBranchIsStillOk() throws Exception {
        CompanyBranch branch = saveBranch(
                a.getId(), "Chi nhánh Hà Nội", "Hà Nội", "Số 1 Duy Tân", BranchStatus.ACTIVE);
        Job job = eligibleJob(JobStatus.DRAFT, branch, "HA_NOI");

        branch.setStatus(BranchStatus.INACTIVE);
        companyBranches.save(branch);

        submitJob(job.getId())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.branchId").value(branch.getId().toString()))
                .andExpect(jsonPath("$.branchName").value(branch.getName()));
    }

    @Test
    void draftSaveNeverRequiresProvince() throws Exception {
        Job draft = saveJob(a.getId(), JobStatus.DRAFT);

        putJob(draft.getId(), body("title", "Bản nháp cập nhật"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.title").value("Bản nháp cập nhật"))
                .andExpect(jsonPath("$.provinces", hasSize(0)))
                .andExpect(jsonPath("$.branchId").value(nullValue()));
    }

    @Test
    void rejectedJobPutStaysRejectedButSubmitIsChecked() throws Exception {
        Job rejected = eligibleJob(JobStatus.REJECTED, null, "HA_NOI");

        Map<String, Object> req = fullBody();
        req.put("title", "Đã chỉnh sửa theo góp ý");
        req.put("provinceCodes", List.of());
        putJob(rejected.getId(), req)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.title").value("Đã chỉnh sửa theo góp ý"));

        submitJob(rejected.getId())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.provinceCodes").value("Vui lòng chọn ít nhất một tỉnh/thành"));

        assertThat(reload(rejected).getStatus()).isEqualTo(JobStatus.REJECTED);
    }

    @Test
    void editApprovedJobClearingProvincesIs400AndStaysApproved() throws Exception {
        Job approved = eligibleJob(JobStatus.APPROVED, null, "HA_NOI");

        Map<String, Object> req = fullBody();
        req.put("title", "Tiêu đề sửa nhưng xoá hết tỉnh");
        req.put("provinceCodes", List.of());
        putJob(approved.getId(), req)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.provinceCodes").value("Vui lòng chọn ít nhất một tỉnh/thành"));

        Job after = reload(approved);
        assertThat(after.getStatus()).isEqualTo(JobStatus.APPROVED);
        assertThat(after.getTitle()).isEqualTo("Lập trình viên Java");
        assertThat(jobProvinces.findByJobId(approved.getId()))
                .extracting(p -> p.getProvinceCode()).containsExactly("HA_NOI");
    }

    @Test
    void editApprovedJobWithProvincesGoesPending() throws Exception {
        Job approved = eligibleJob(JobStatus.APPROVED, null, "HA_NOI");

        Map<String, Object> req = fullBody();
        req.put("provinceCodes", List.of("DA_NANG", "HA_NOI"));
        putJob(approved.getId(), req)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.city").value("Hà Nội, Đà Nẵng"))
                .andExpect(jsonPath("$.provinces", hasSize(2)));

        Job after = reload(approved);
        assertThat(after.getStatus()).isEqualTo(JobStatus.PENDING);
        assertThat(jobProvinces.findByJobId(approved.getId())).hasSize(2);
    }

    @Test
    void putSkillsOnApprovedWithoutProvinceIs400AndStaysApproved() throws Exception {
        Job withoutProvince = eligibleJob(JobStatus.APPROVED, null);

        putSkills(withoutProvince.getId(), List.of(skill(JAVA, true, 70), skill(SQL, false, 50)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.provinceCodes").value("Vui lòng chọn ít nhất một tỉnh/thành"));

        assertThat(reload(withoutProvince).getStatus()).isEqualTo(JobStatus.APPROVED);
        assertThat(jobSkills.findByJobId(withoutProvince.getId()))
                .extracting(JobSkill::getSkillId)
                .containsExactly(JAVA);

        Job withProvince = eligibleJob(JobStatus.APPROVED, null, "HA_NOI");
        putSkills(withProvince.getId(), List.of(skill(JAVA, true, 70), skill(SQL, false, 50)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"));

        assertThat(reload(withProvince).getStatus()).isEqualTo(JobStatus.PENDING);
    }

    @Test
    void staffReviewIgnoresBranchStatus() throws Exception {
        CompanyBranch branch = saveBranch(
                a.getId(), "Chi nhánh Đà Nẵng", "Đà Nẵng", "Số 28 Nguyễn Tri Phương", BranchStatus.ACTIVE);
        Job job = eligibleJob(JobStatus.DRAFT, branch, "DA_NANG");

        submitJob(job.getId())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"));

        branch.setStatus(BranchStatus.INACTIVE);
        companyBranches.save(branch);

        mvc.perform(get("/staff/jobs/" + job.getId()).header("Authorization", staff()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.job.branchId").value(branch.getId().toString()))
                .andExpect(jsonPath("$.job.branchName").value(branch.getName()))
                .andExpect(jsonPath("$.job.city").value("Đà Nẵng"));

        mvc.perform(post("/staff/jobs/" + job.getId() + "/approve").header("Authorization", staff()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.job.status").value("APPROVED"))
                .andExpect(jsonPath("$.job.city").value("Đà Nẵng"))
                .andExpect(jsonPath("$.job.branchId").value(branch.getId().toString()))
                .andExpect(jsonPath("$.job.branchName").value(branch.getName()));

        Job after = reload(job);
        assertThat(after.getStatus()).isEqualTo(JobStatus.APPROVED);
        assertThat(after.getCity()).isEqualTo("Đà Nẵng");
    }

    // ---- tiện ích ----

    private static LocalDate today() {
        return LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
    }

    private String hr1() {
        return "Bearer " + token(HR1, Role.HR);
    }

    private String staff() {
        return "Bearer " + token(STAFF, Role.STAFF);
    }

    private Job eligibleJob(JobStatus status, CompanyBranch branch, String... provinceCodes) {
        Job job = new Job();
        job.setCompanyId(a.getId());
        job.setTitle("Lập trình viên Java");
        job.setPosition("Backend");
        job.setLevel(JobLevel.JUNIOR);
        job.setType(JobType.FULLTIME);
        job.setQuantity(2);
        job.setCity(branch != null ? branch.getCity() : "Hà Nội");
        job.setAddress(branch != null ? branch.getAddress() : "Số 1 Duy Tân");
        job.setBranchId(branch != null ? branch.getId() : null);
        job.setWorkMode(WorkMode.ONSITE);
        job.setSalaryMin(10_000_000L);
        job.setSalaryMax(20_000_000L);
        job.setDescription("Phát triển API");
        job.setDeadline(today().plusDays(10));
        job.setStatus(status);
        job.setCreatedBy(HR1);
        if (status == JobStatus.REJECTED || status == JobStatus.APPROVED) {
            job.setReviewedBy(STAFF);
            job.setReviewedAt(Instant.parse("2026-11-10T03:00:00Z"));
        }
        if (status == JobStatus.REJECTED) {
            job.setRejectReason("Thiếu mô tả công việc");
        }
        Job saved = jobs.save(job);
        jobSkills.save(new JobSkill(saved.getId(), JAVA, true, 60));
        saveJobProvinces(saved.getId(), provinceCodes);
        return saved;
    }

    private Job reload(Job job) {
        return jobs.findById(job.getId()).orElseThrow();
    }

    private static Map<String, Object> body(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    private static Map<String, Object> skill(UUID id, Boolean required, Integer minScore) {
        return body("skillId", id.toString(), "required", required, "minScore", minScore);
    }

    private static Map<String, Object> fullBody() {
        return body(
                "title", "Lập trình viên Java",
                "position", "Backend",
                "level", "JUNIOR",
                "type", "FULLTIME",
                "quantity", 2,
                "provinceCodes", List.of("HA_NOI"),
                "workMode", "ONSITE",
                "salaryMin", 10_000_000L,
                "salaryMax", 20_000_000L,
                "description", "Phát triển API",
                "deadline", today().plusDays(10).toString());
    }

    private ResultActions submitJob(UUID id) throws Exception {
        return mvc.perform(post("/jobs/" + id + "/submit").header("Authorization", hr1()));
    }

    private ResultActions putJob(UUID id, Object reqBody) throws Exception {
        return mvc.perform(put("/jobs/" + id).header("Authorization", hr1())
                .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(reqBody)));
    }

    private ResultActions putSkills(UUID id, Object reqBody) throws Exception {
        return mvc.perform(put("/jobs/" + id + "/skills").header("Authorization", hr1())
                .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(reqBody)));
    }
}
