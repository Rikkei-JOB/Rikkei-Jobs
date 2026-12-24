package com.rikkei.jobs.company;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.entity.Job;
import com.rikkei.jobs.company.entity.JobLevel;
import com.rikkei.jobs.company.entity.JobSkill;
import com.rikkei.jobs.company.entity.JobStatus;
import com.rikkei.jobs.company.entity.WorkMode;
import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import com.rikkei.jobs.company.util.JobRules;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Bảng việc làm công khai: không cần token, chỉ tin APPROVED còn hạn của công ty ACTIVE. */
class PublicJobApiTest extends CompanyApiTestSupport {

    private static final UUID JAVA = UUID.fromString("00000000-0000-0000-0001-000000000001");
    private static final UUID REACT = UUID.fromString("00000000-0000-0000-0001-000000000002");

    private final LocalDate today = JobRules.today(Clock.systemUTC());
    private Company active;
    private Job backend;
    private Job frontend;

    @BeforeEach
    void seed() {
        active = saveCompany("2000000001", CompanyStatus.ACTIVE);
        active.setName("Công ty Sông Hồng");
        active.setCity("Hà Nội");
        companies.save(active);
        Company locked = saveCompany("2000000002", CompanyStatus.LOCKED);

        backend = job(active, "Java Backend Developer", JobStatus.APPROVED, today.plusDays(10), 15_000_000L, 25_000_000L);
        backend.setPosition("Backend Developer");
        backend.setLevel(JobLevel.JUNIOR);
        backend.setWorkMode(WorkMode.HYBRID);
        backend.setCity("Hà Nội");
        jobs.save(backend);
        jobSkills.save(new JobSkill(backend.getId(), JAVA, true, 60));

        frontend = job(active, "Frontend Engineer", JobStatus.APPROVED, today, 30_000_000L, 45_000_000L);
        frontend.setLevel(JobLevel.MIDDLE);
        frontend.setCity("TP. Hồ Chí Minh");
        jobs.save(frontend);
        jobSkills.save(new JobSkill(frontend.getId(), REACT, true, 50));
        jobSkills.save(new JobSkill(frontend.getId(), JAVA, false, 40));

        job(active, "Tin nháp", JobStatus.DRAFT, today.plusDays(5), null, null);
        for (Job hidden : List.of(
                job(active, "Tin chờ duyệt", JobStatus.PENDING, today.plusDays(5), null, null),
                job(active, "Tin hết hạn", JobStatus.APPROVED, today.minusDays(1), null, null),
                job(locked, "Tin của công ty bị khoá", JobStatus.APPROVED, today.plusDays(5), null, null))) {
            hidden.setPosition("Backend Developer");
            hidden.setCity("Hà Nội");
            jobs.save(hidden);
            jobSkills.save(new JobSkill(hidden.getId(), JAVA, true, 60));
        }
    }

    private Job job(Company company, String title, JobStatus status, LocalDate deadline, Long min, Long max) {
        Job job = saveJob(company.getId(), status);
        job.setTitle(title);
        job.setDeadline(deadline);
        job.setSalaryMin(min);
        job.setSalaryMax(max);
        return jobs.save(job);
    }

    @Test
    void listShowsOnlyVisibleJobsWithoutToken() throws Exception {
        mvc.perform(get("/public/jobs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[*].title", containsInAnyOrder("Java Backend Developer", "Frontend Engineer")))
                .andExpect(jsonPath("$.items[0].company.name").value("Công ty Sông Hồng"))
                .andExpect(jsonPath("$.items[0].company.taxCode").doesNotExist())
                .andExpect(jsonPath("$.items[0].status").doesNotExist())
                .andExpect(jsonPath("$.items[0].matchScore").doesNotExist());
    }

    /** DN-07: token sai hay token hợp lệ của ứng viên đều không chặn trang công khai. */
    @Test
    void publicListIgnoresMissingOrInvalidToken() throws Exception {
        mvc.perform(get("/public/jobs").header("Authorization", "Bearer abc"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(2));
        mvc.perform(get("/public/jobs/" + backend.getId()).header("Authorization", "Bearer abc"))
                .andExpect(status().isOk());
        mvc.perform(get("/public/jobs").header("Authorization", "Bearer " + token(Role.CANDIDATE)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(2));
    }

    @Test
    void keywordMatchesTitleCompanyOrSkill() throws Exception {
        mvc.perform(get("/public/jobs").param("q", "BACKEND"))
                .andExpect(jsonPath("$.items[*].title", contains("Java Backend Developer")));
        mvc.perform(get("/public/jobs").param("q", "sông hồng")).andExpect(jsonPath("$.total").value(2));
        // Từ khoá không khớp chữ nào nhưng frontend gửi kèm id kỹ năng React.
        mvc.perform(get("/public/jobs").param("q", "reactjs").param("qSkillIds", REACT.toString()))
                .andExpect(jsonPath("$.items[*].title", contains("Frontend Engineer")))
                .andExpect(jsonPath("$.items[0].skills[0].skillId").value(REACT.toString()));
        mvc.perform(get("/public/jobs").param("q", "100%")).andExpect(jsonPath("$.total").value(0));
    }

    /** Lọc chính xác theo mã tỉnh trong job_provinces; JD không có tỉnh không khớp mã nào. */
    @Test
    void filtersByProvinceCode() throws Exception {
        saveJobProvinces(backend.getId(), "HA_NOI", "DA_NANG");
        saveJobProvinces(frontend.getId(), "HO_CHI_MINH");
        Job noProvince = job(active, "Tin chưa gắn tỉnh", JobStatus.APPROVED, today.plusDays(3), null, null);
        noProvince.setCity("Hà Nội");
        jobs.save(noProvince);

        mvc.perform(get("/public/jobs").param("provinceCode", "HA_NOI")).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].title", contains("Java Backend Developer")));
        mvc.perform(get("/public/jobs").param("provinceCode", "DA_NANG"))
                .andExpect(jsonPath("$.items[*].title", contains("Java Backend Developer")));
        mvc.perform(get("/public/jobs").param("provinceCode", "HO_CHI_MINH"))
                .andExpect(jsonPath("$.items[*].title", contains("Frontend Engineer")));
        // Mã lạ hoặc sai hoa thường: danh sách rỗng, không lỗi.
        mvc.perform(get("/public/jobs").param("provinceCode", "XXX")).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));
        mvc.perform(get("/public/jobs").param("provinceCode", "ha_noi")).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));

        // Kết hợp AND với bộ lọc khác.
        mvc.perform(get("/public/jobs").param("provinceCode", "HA_NOI").param("q", "backend"))
                .andExpect(jsonPath("$.items[*].title", contains("Java Backend Developer")));
        mvc.perform(get("/public/jobs").param("provinceCode", "HA_NOI").param("q", "frontend"))
                .andExpect(jsonPath("$.total").value(0));
        mvc.perform(get("/public/jobs").param("provinceCode", "HA_NOI").param("workMode", "HYBRID"))
                .andExpect(jsonPath("$.items[*].title", contains("Java Backend Developer")));
        mvc.perform(get("/public/jobs").param("provinceCode", "HA_NOI").param("workMode", "REMOTE"))
                .andExpect(jsonPath("$.total").value(0));

        // Không gửi provinceCode: như cũ (2 tin seed + tin chưa gắn tỉnh); city khớp một phần vẫn chạy.
        mvc.perform(get("/public/jobs")).andExpect(jsonPath("$.total").value(3));
        mvc.perform(get("/public/jobs").param("city", "Hà Nội"))
                .andExpect(jsonPath("$.items[*].title", containsInAnyOrder("Java Backend Developer", "Tin chưa gắn tỉnh")));
    }

    @Test
    void filtersByPosition() throws Exception {
        mvc.perform(get("/public/jobs").param("position", "backend"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].title", contains("Java Backend Developer")));
        mvc.perform(get("/public/jobs").param("position", "BACKEND DEV"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].title", contains("Java Backend Developer")));
        // frontend có position NULL nên bị loại dù tiêu đề chứa "Engineer".
        mvc.perform(get("/public/jobs").param("position", "Engineer"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void positionEscapesLikeWildcards() throws Exception {
        mvc.perform(get("/public/jobs").param("position", "100%"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));
        mvc.perform(get("/public/jobs").param("position", "_"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void skillIdsKeepsJobsWithAnyListedSkill() throws Exception {
        mvc.perform(get("/public/jobs").param("skillIds", REACT.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].title", contains("Frontend Engineer")));
        // frontend có JAVA là kỹ năng ưu tiên nên cả hai JD đều khớp.
        mvc.perform(get("/public/jobs").param("skillIds", JAVA.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[*].title", containsInAnyOrder("Java Backend Developer", "Frontend Engineer")));
        mvc.perform(get("/public/jobs").param("skillIds", REACT + "," + JAVA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[*].title", containsInAnyOrder("Java Backend Developer", "Frontend Engineer")));
        mvc.perform(get("/public/jobs").param("skillIds", UUID.randomUUID().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void skillIdsCombineWithOtherFilters() throws Exception {
        mvc.perform(get("/public/jobs").param("skillIds", JAVA.toString()).param("city", "hồ chí minh"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].title", contains("Frontend Engineer")));
        mvc.perform(get("/public/jobs").param("skillIds", JAVA.toString()).param("level", "JUNIOR"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].title", contains("Java Backend Developer")));
        mvc.perform(get("/public/jobs").param("skillIds", REACT.toString()).param("position", "backend"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void qSkillIdsOnlyWidenKeyword() throws Exception {
        mvc.perform(get("/public/jobs").param("q", "reactjs").param("qSkillIds", REACT.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].title", contains("Frontend Engineer")));
        mvc.perform(get("/public/jobs").param("q", "reactjs").param("qSkillIds", REACT.toString())
                        .param("skillIds", JAVA.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].title", contains("Frontend Engineer")));
        mvc.perform(get("/public/jobs").param("q", "backend").param("qSkillIds", REACT.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[*].title", containsInAnyOrder("Java Backend Developer", "Frontend Engineer")));
        mvc.perform(get("/public/jobs").param("q", "backend").param("qSkillIds", REACT.toString())
                        .param("skillIds", REACT.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].title", contains("Frontend Engineer")));
        mvc.perform(get("/public/jobs").param("qSkillIds", REACT.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].title", contains("Frontend Engineer")));
    }

    @Test
    void emptySkillIdsMeansNoFilter() throws Exception {
        mvc.perform(get("/public/jobs").param("skillIds", ""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2));
        mvc.perform(get("/public/jobs").param("qSkillIds", ""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2));
    }

    @Test
    void invalidSkillIdIsBadRequest() throws Exception {
        mvc.perform(get("/public/jobs").param("skillIds", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
        mvc.perform(get("/public/jobs").param("qSkillIds", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }

    @Test
    void hiddenJobsStayHiddenUnderEveryFilter() throws Exception {
        mvc.perform(get("/public/jobs")
                        .param("position", "backend")
                        .param("city", "hà nội")
                        .param("skillIds", JAVA.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[*].title", contains("Java Backend Developer")));
    }

    @Test
    void filtersCityLevelModeAndSalary() throws Exception {
        mvc.perform(get("/public/jobs").param("city", "hồ chí minh"))
                .andExpect(jsonPath("$.items[*].title", contains("Frontend Engineer")));
        mvc.perform(get("/public/jobs").param("level", "JUNIOR").param("workMode", "HYBRID"))
                .andExpect(jsonPath("$.items[*].title", contains("Java Backend Developer")));
        mvc.perform(get("/public/jobs").param("salaryFrom", "30000000"))
                .andExpect(jsonPath("$.items[*].title", contains("Frontend Engineer")));
        mvc.perform(get("/public/jobs").param("salaryFrom", "15000000").param("salaryTo", "30000000"))
                .andExpect(jsonPath("$.total").value(2));
        mvc.perform(get("/public/jobs").param("companyId", UUID.randomUUID().toString()))
                .andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void sortsBySalaryAndPaginates() throws Exception {
        mvc.perform(get("/public/jobs").param("sort", "salary"))
                .andExpect(jsonPath("$.items[*].title", contains("Frontend Engineer", "Java Backend Developer")));
        mvc.perform(get("/public/jobs").param("size", "1").param("page", "2"))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.page").value(2));
        mvc.perform(get("/public/jobs").param("sort", "random")).andExpect(status().isBadRequest());
        mvc.perform(get("/public/jobs").param("size", "101")).andExpect(status().isBadRequest());
        mvc.perform(get("/public/jobs").param("level", "BOSS")).andExpect(status().isBadRequest());
    }

    @Test
    void detailHidesJobsCandidatesCannotSee() throws Exception {
        mvc.perform(get("/public/jobs/" + backend.getId())).andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Java Backend Developer"))
                .andExpect(jsonPath("$.company.id").value(active.getId().toString()))
                .andExpect(jsonPath("$.skills[0].required").value(true))
                .andExpect(jsonPath("$.rejectReason").doesNotExist());
        for (Job hidden : jobs.findAll()) {
            if (!hidden.getId().equals(backend.getId()) && !hidden.getId().equals(frontend.getId())) {
                mvc.perform(get("/public/jobs/" + hidden.getId())).andExpect(status().isNotFound());
            }
        }
    }

    @Test
    void companiesListActiveOnesWithOpenJobCounts() throws Exception {
        saveCompany("2000000003", CompanyStatus.ACTIVE);
        mvc.perform(get("/public/companies")).andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].name").value("Công ty Sông Hồng"))
                .andExpect(jsonPath("$[0].openJobs").value(2))
                .andExpect(jsonPath("$[1].openJobs").value(0));
        mvc.perform(get("/public/companies/" + active.getId())).andExpect(status().isOk())
                .andExpect(jsonPath("$.openJobs").value(2))
                .andExpect(jsonPath("$.taxCode").doesNotExist());
        Company locked = companies.findAll().stream().filter(c -> c.getStatus() == CompanyStatus.LOCKED).findFirst().orElseThrow();
        mvc.perform(get("/public/companies/" + locked.getId())).andExpect(status().isNotFound());
    }
}
