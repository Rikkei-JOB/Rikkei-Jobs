package com.rikkei.jobs.company;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.company.config.DevDataSeeder;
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
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

/*
 * Database H2 riêng: seed chạy ngay khi context khởi động, trước cleanTables(). Nếu dùng chung DB "company" với
 * các lớp test khác, dữ liệu chúng để lại (ví dụ công ty có mã số thuế 0101234567) làm seed vi phạm UNIQUE và
 * context không lên. Lỗi chỉ lộ ra theo thứ tự chạy lớp (Linux trên CI khác Windows).
 */
@TestPropertySource(properties = {
    "app.dev-data.enabled=true",
    "spring.datasource.url=jdbc:h2:mem:company-seeder;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE"
})
class DevDataSeederTest extends CompanyApiTestSupport {

    private static final UUID A = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID B = UUID.fromString("00000000-0000-0000-0000-0000000000b2");
    private static final UUID C = UUID.fromString("00000000-0000-0000-0000-0000000000c3");
    private static final UUID HR_NEW = UUID.fromString("00000000-0000-0000-0001-000000000003");
    private static final UUID STAFF1 = UUID.fromString("00000000-0000-0000-0001-000000000005");

    @Autowired DevDataSeeder seeder;

    @Test
    void seedsSampleCompaniesAndHrLinksAndIsIdempotent() throws Exception {
        // cleanTables() của lớp nền đã xoá dữ liệu do runner chạy lúc khởi động; seed lại từ đầu.
        seeder.run(null);
        assertSeeded();

        seeder.run(null);
        assertSeeded();
    }

    @Test
    void seederDoesNotOverwriteExistingJobs() {
        seeder.run(null);
        Job jd1 = jobs.findById(jobId(1)).orElseThrow();
        jd1.setBranchId(null);
        jobs.save(jd1);

        seeder.run(null);

        assertThat(jobs.findById(jobId(1)).orElseThrow().getBranchId()).isNull();
    }

    private static UUID branchId(int n) {
        return UUID.fromString(String.format("00000000-0000-0000-0005-%012d", n));
    }

    private void assertBranch(int n, String name, String city, String provinceCode, String address,
            BranchStatus status) {
        CompanyBranch b = companyBranches.findById(branchId(n)).orElseThrow();
        assertThat(b.getCompanyId()).isEqualTo(A);
        assertThat(b.getName()).isEqualTo(name);
        assertThat(b.getNameLower()).isNotBlank();
        assertThat(b.getCity()).isEqualTo(city);
        assertThat(b.getProvinceCode()).isEqualTo(provinceCode);
        assertThat(b.getAddress()).isEqualTo(address);
        assertThat(b.getStatus()).isEqualTo(status);
    }

    private void assertSeededBranches() {
        assertThat(companyBranches.count()).isEqualTo(3);
        assertThat(companyBranches.findAll()).allMatch(b -> A.equals(b.getCompanyId()));
        assertBranch(1, "Trụ sở Hà Nội", "Hà Nội", "HA_NOI", "Số 1 Duy Tân, Cầu Giấy, Hà Nội",
                BranchStatus.ACTIVE);
        assertBranch(2, "Chi nhánh Đà Nẵng", "Đà Nẵng", "DA_NANG", "Số 10 Bạch Đằng, Hải Châu, Đà Nẵng",
                BranchStatus.ACTIVE);
        assertBranch(3, "Chi nhánh Hồ Chí Minh (tạm đóng)", "Hồ Chí Minh", "HO_CHI_MINH",
                "Số 25 Nguyễn Huệ, Quận 1, Hồ Chí Minh", BranchStatus.INACTIVE);

        for (Job j : jobs.findAll()) {
            if (j.getBranchId() == null) {
                continue;
            }
            CompanyBranch b = companyBranches.findById(j.getBranchId()).orElseThrow();
            assertThat(j.getCompanyId()).isEqualTo(b.getCompanyId());
            assertThat(j.getCity()).isEqualTo(b.getCity());
            assertThat(j.getAddress()).isEqualTo(b.getAddress());
        }
        for (int n : new int[] {1, 2, 3, 6, 7, 12}) {
            assertThat(jobs.findById(jobId(n)).orElseThrow().getBranchId()).isEqualTo(branchId(1));
        }
        assertThat(jobs.findById(jobId(13)).orElseThrow().getBranchId()).isEqualTo(branchId(2));
        Job draft = jobs.findById(jobId(4)).orElseThrow();
        assertThat(draft.getStatus()).isEqualTo(JobStatus.DRAFT);
        assertThat(draft.getBranchId()).isEqualTo(branchId(3));
        assertThat(jobs.findById(jobId(5)).orElseThrow().getBranchId()).isNull();
        assertThat(jobs.findById(jobId(10)).orElseThrow().getBranchId()).isNull();
        assertThat(jobs.findAll()).filteredOn(j -> !A.equals(j.getCompanyId()))
                .isNotEmpty().allMatch(j -> j.getBranchId() == null);
    }

    private void assertSeededJobs() {
        assertThat(jobs.count()).isEqualTo(17);
        List<Job> aJobs = jobs.findAll();
        assertThat(jobs.findById(jobId(8)).orElseThrow()).satisfies(j -> {
            assertThat(j.getCompanyId()).isEqualTo(B);
            assertThat(j.getStatus()).isEqualTo(JobStatus.APPROVED);
            assertThat(j.getCreatedBy()).isEqualTo(HR2);
            assertThat(j.getType()).isEqualTo(JobType.INTERNSHIP);
            assertThat(jobSkills.findByJobId(j.getId())).hasSize(1);
        });
        assertThat(jobs.findById(jobId(9)).orElseThrow()).satisfies(j -> {
            assertThat(j.getCompanyId()).isEqualTo(B);
            assertThat(j.getStatus()).isEqualTo(JobStatus.PENDING);
            assertThat(j.getCreatedBy()).isEqualTo(HR2);
            assertThat(j.getType()).isEqualTo(JobType.FULLTIME);
            assertThat(jobSkills.findByJobId(j.getId())).hasSize(1);
        });
        assertThat(aJobs).filteredOn(j -> j.getStatus() == JobStatus.APPROVED || j.getStatus() == JobStatus.REJECTED || j.getStatus() == JobStatus.CLOSED)
                .isNotEmpty().allMatch(j -> j.getReviewedAt() != null);
        assertThat(aJobs.stream().filter(j -> A.equals(j.getCompanyId())).toList()).hasSize(11).allMatch(j -> HR1.equals(j.getCreatedBy()));
        assertThat(aJobs.stream().filter(j -> A.equals(j.getCompanyId())).toList()).extracting(Job::getStatus).containsExactlyInAnyOrder(
                JobStatus.REJECTED, JobStatus.PENDING, JobStatus.APPROVED, JobStatus.DRAFT, JobStatus.CLOSED,
                JobStatus.APPROVED, JobStatus.APPROVED, JobStatus.APPROVED, JobStatus.APPROVED, JobStatus.APPROVED,
                JobStatus.APPROVED);

        Job backend = jobs.findById(jobId(6)).orElseThrow();
        assertThat(backend.getStatus()).isEqualTo(JobStatus.APPROVED);
        List<JobSkill> backendSkills = jobSkills.findByJobId(backend.getId());
        assertThat(backendSkills).hasSize(6);
        assertThat(backendSkills.stream().filter(JobSkill::isRequired).count()).isEqualTo(3);
        assertThat(backendSkills).filteredOn(s -> s.getSkillId().equals(
                UUID.fromString("00000000-0000-0000-0001-000000000003"))).singleElement()
                .satisfies(s -> assertThat(s.getMinScore()).isEqualTo(90));

        Job fresher = jobs.findById(jobId(7)).orElseThrow();
        assertThat(fresher.getStatus()).isEqualTo(JobStatus.APPROVED);
        List<JobSkill> fresherSkills = jobSkills.findByJobId(fresher.getId());
        assertThat(fresherSkills).hasSize(3);
        assertThat(fresherSkills).allMatch(s -> s.isRequired() && s.getMinScore() == 60);

        Job junior = jobs.findById(jobId(1)).orElseThrow();
        assertThat(junior.getTitle()).isEqualTo("Junior Backend Developer (Java/Spring Boot)");
        assertThat(junior.getStatus()).isEqualTo(JobStatus.REJECTED);
        assertThat(junior.getRejectReason()).isEqualTo("Mức lương chưa rõ đơn vị, phần quyền lợi còn sơ sài.");
        List<JobSkill> skills = jobSkills.findByJobId(junior.getId());
        assertThat(skills).hasSize(9);
        assertThat(skills.stream().filter(JobSkill::isRequired).count()).isEqualTo(6);

        Job tester = jobs.findById(jobId(3)).orElseThrow();
        assertThat(tester.getStatus()).isEqualTo(JobStatus.APPROVED);
        assertThat(tester.getType()).isEqualTo(JobType.INTERNSHIP);
        assertThat(tester.getDeadline()).isAfter(LocalDate.now().plusDays(30));

        Job draft = jobs.findById(jobId(4)).orElseThrow();
        assertThat(draft.getDeadline()).isNull();
        assertThat(jobSkills.findByJobId(draft.getId())).isEmpty();
        assertThat(jobs.findById(jobId(5)).orElseThrow().getDeadline()).isBefore(LocalDate.now());

        assertDn04Jobs();
    }

    private void assertDn04Jobs() {
        Job expired = jobs.findById(jobId(10)).orElseThrow();
        assertThat(expired.getStatus()).isEqualTo(JobStatus.APPROVED);
        assertThat(expired.getCompanyId()).isEqualTo(A);
        assertThat(expired.getDeadline()).isBefore(LocalDate.now());
        assertThat(jobSkills.findByJobId(expired.getId())).hasSize(2);

        Job lockedCompanyJob = jobs.findById(jobId(11)).orElseThrow();
        assertThat(lockedCompanyJob.getStatus()).isEqualTo(JobStatus.APPROVED);
        assertThat(lockedCompanyJob.getCompanyId()).isEqualTo(C);
        assertThat(lockedCompanyJob.getCreatedBy()).isEqualTo(STAFF1);
        assertThat(lockedCompanyJob.getDeadline()).isAfter(LocalDate.now().plusDays(30));
        assertThat(jobSkills.findByJobId(lockedCompanyJob.getId())).hasSize(2);

        for (int n = 12; n <= 16; n++) {
            Job j = jobs.findById(jobId(n)).orElseThrow();
            assertThat(j.getStatus()).isEqualTo(JobStatus.APPROVED);
            assertThat(j.getDeadline()).isAfter(LocalDate.now().plusDays(30));
        }

        List<JobSkill> jd12Skills = jobSkills.findByJobId(jobId(12));
        assertThat(jd12Skills).hasSize(5);
        assertThat(jd12Skills.stream().filter(JobSkill::isRequired).count()).isEqualTo(3);
        assertThat(jobSkills.findByJobId(jobId(13))).hasSize(4);
        assertThat(jobSkills.findByJobId(jobId(14))).hasSize(4);
        assertThat(jobSkills.findByJobId(jobId(15))).hasSize(4);
        assertThat(jobSkills.findByJobId(jobId(16))).hasSize(3);

        Job jd13 = jobs.findById(jobId(13)).orElseThrow();
        assertThat(jd13.getCity()).isEqualTo("Đà Nẵng");
        assertThat(jd13.getWorkMode()).isEqualTo(WorkMode.REMOTE);

        Job jd14 = jobs.findById(jobId(14)).orElseThrow();
        assertThat(jd14.getCompanyId()).isEqualTo(B);
        assertThat(jd14.getLevel()).isEqualTo(JobLevel.JUNIOR);
        assertThat(jd14.getWorkMode()).isEqualTo(WorkMode.ONSITE);

        Job jd15 = jobs.findById(jobId(15)).orElseThrow();
        assertThat(jd15.getLevel()).isEqualTo(JobLevel.SENIOR);
        assertThat(jd15.getSalaryMax()).isEqualTo(50_000_000L);

        Job jd16 = jobs.findById(jobId(16)).orElseThrow();
        assertThat(jd16.getCity()).isEqualTo("Đà Nẵng");

        Set<UUID> activeCompanyIds = companies.findAll().stream()
                .filter(c -> c.getStatus() == CompanyStatus.ACTIVE)
                .map(Company::getId)
                .collect(Collectors.toSet());
        List<Job> activeVisibleJobs = jobs.findAll().stream()
                .filter(j -> activeCompanyIds.contains(j.getCompanyId()))
                .filter(j -> j.getStatus() == JobStatus.APPROVED)
                .filter(j -> j.getDeadline() == null || !j.getDeadline().isBefore(LocalDate.now()))
                .toList();
        assertThat(activeVisibleJobs).hasSize(10);
        assertThat(activeVisibleJobs).extracting(Job::getCity)
                .contains("Hà Nội", "Đà Nẵng", "Hồ Chí Minh");
    }

    private static UUID jobId(int n) {
        return UUID.fromString(String.format("00000000-0000-0000-0003-%012d", n));
    }

    private List<String> provinceCodes(int n) {
        return jobProvinces.findByJobId(jobId(n)).stream().map(p -> p.getProvinceCode()).sorted().toList();
    }

    private void assertSeededJobProvinces() {
        assertThat(provinceCodes(1)).containsExactly("HA_NOI");
        assertThat(provinceCodes(4)).containsExactly("HO_CHI_MINH");
        assertThat(provinceCodes(13)).containsExactly("DA_NANG");
        assertThat(provinceCodes(14)).containsExactly("HO_CHI_MINH");
        assertThat(provinceCodes(16)).containsExactly("DA_NANG");
        // JD nhiều tỉnh mẫu: city ghép theo thứ tự danh mục, có đúng hai dòng job_provinces.
        Job multi = jobs.findById(jobId(17)).orElseThrow();
        assertThat(multi.getCity()).isEqualTo("Hà Nội, Đà Nẵng");
        assertThat(multi.getStatus()).isEqualTo(JobStatus.APPROVED);
        assertThat(provinceCodes(17)).containsExactly("DA_NANG", "HA_NOI");
        // Mỗi JD mẫu một tỉnh có đúng một dòng; JD nhiều tỉnh hai dòng.
        for (Job j : jobs.findAll()) {
            int expected = jobId(17).equals(j.getId()) ? 2 : 1;
            assertThat(jobProvinces.findByJobId(j.getId())).hasSize(expected);
        }
        assertThat(jobProvinces.count()).isEqualTo(jobs.count() + 1);
    }

    private void assertSeeded() {
        assertSeededJobs();
        assertSeededJobProvinces();
        assertSeededBranches();
        assertThat(companies.count()).isEqualTo(3);
        assertThat(companyHrs.count()).isEqualTo(3);

        Company a = companies.findById(A).orElseThrow();
        assertThat(a.getName()).isEqualTo("Công ty A");
        assertThat(a.getTaxCode()).isEqualTo("0101234567");
        assertThat(a.getIndustry()).isEqualTo("Phần mềm");
        assertThat(a.getSize()).isEqualTo("51-200");
        assertThat(a.getCity()).isEqualTo("Hà Nội");
        assertThat(a.getStatus()).isEqualTo(CompanyStatus.ACTIVE);
        assertThat(a.getCreatedBy()).isEqualTo(STAFF1);

        Company b = companies.findById(B).orElseThrow();
        assertThat(b.getName()).isEqualTo("Công ty B");
        assertThat(b.getTaxCode()).isEqualTo("0109876543210");
        assertThat(b.getIndustry()).isEqualTo("Thương mại điện tử");
        assertThat(b.getSize()).isEqualTo("201-1000");
        assertThat(b.getCity()).isEqualTo("Hồ Chí Minh");
        assertThat(b.getStatus()).isEqualTo(CompanyStatus.ACTIVE);
        assertThat(b.getCreatedBy()).isEqualTo(STAFF1);

        Company c = companies.findById(C).orElseThrow();
        assertThat(c.getName()).isEqualTo("Công ty C (đã khoá)");
        assertThat(c.getTaxCode()).isEqualTo("0105555555");
        assertThat(c.getIndustry()).isEqualTo("Dịch vụ CNTT");
        assertThat(c.getSize()).isEqualTo("1-50");
        assertThat(c.getCity()).isEqualTo("Hà Nội");
        assertThat(c.getStatus()).isEqualTo(CompanyStatus.LOCKED);
        assertThat(c.getCreatedBy()).isEqualTo(STAFF1);

        assertThat(companyHrs.findById(HR1).orElseThrow().getCompanyId()).isEqualTo(A);
        assertThat(companyHrs.findById(HR_NEW).orElseThrow().getCompanyId()).isEqualTo(A);
        assertThat(companyHrs.findById(HR2).orElseThrow().getCompanyId()).isEqualTo(B);
    }
}
