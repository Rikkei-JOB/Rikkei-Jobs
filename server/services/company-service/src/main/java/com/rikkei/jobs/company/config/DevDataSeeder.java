package com.rikkei.jobs.company.config;

import com.rikkei.jobs.company.entity.BranchStatus;
import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyBranch;
import com.rikkei.jobs.company.entity.CompanyHr;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.entity.Job;
import com.rikkei.jobs.company.entity.JobLevel;
import com.rikkei.jobs.company.entity.JobProvince;
import com.rikkei.jobs.company.entity.JobSkill;
import com.rikkei.jobs.company.entity.JobStatus;
import com.rikkei.jobs.company.entity.JobType;
import com.rikkei.jobs.company.entity.WorkMode;
import com.rikkei.jobs.company.repository.CompanyBranchRepository;
import com.rikkei.jobs.company.repository.CompanyHrRepository;
import com.rikkei.jobs.company.repository.CompanyRepository;
import com.rikkei.jobs.company.repository.JobProvinceRepository;
import com.rikkei.jobs.company.repository.JobRepository;
import com.rikkei.jobs.company.repository.JobSkillRepository;
import com.rikkei.jobs.company.util.JobRules;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Dữ liệu mẫu: Công ty A, Công ty B (ACTIVE), Công ty C (LOCKED, không có HR, minh hoạ JD không được hiện ở
 * /public/jobs), liên kết HR theo tài khoản mẫu của identity-service, ba chi nhánh của Công ty A và 17 JD (JD1–JD9 cũ, thêm JD10–JD16 cho DN-04, JD17 nhiều tỉnh cho UI-02,
 * trong đó JD10 hết hạn cũng không được hiện ở /public/jobs).
 * Chạy lại không tạo bản ghi trùng. Chỉ bật ở dev/test (app.dev-data.enabled=true).
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.dev-data.enabled", havingValue = "true")
public class DevDataSeeder implements ApplicationRunner {

    // Các UUID dưới đây phải khớp với DevDataSeeder của identity-service (company-service không phụ thuộc identity).
    static final UUID COMPANY_A_ID = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    static final UUID COMPANY_B_ID = UUID.fromString("00000000-0000-0000-0000-0000000000b2");
    static final UUID COMPANY_C_ID = UUID.fromString("00000000-0000-0000-0000-0000000000c3");
    static final UUID HR1_ID = UUID.fromString("00000000-0000-0000-0001-000000000001");
    static final UUID HR2_ID = UUID.fromString("00000000-0000-0000-0001-000000000002");
    static final UUID HR_NEW_ID = UUID.fromString("00000000-0000-0000-0001-000000000003");
    static final UUID STAFF1_ID = UUID.fromString("00000000-0000-0000-0001-000000000005");

    static final UUID BRANCH_HANOI_ID = branchId(1);
    static final UUID BRANCH_DANANG_ID = branchId(2);
    static final UUID BRANCH_HCM_CLOSED_ID = branchId(3);

    // Thành phố và địa chỉ của chi nhánh; JD gắn chi nhánh phải dùng đúng các giá trị này (snapshot không được lệch).
    private static final String HANOI_CITY = "Hà Nội";
    private static final String HANOI_ADDRESS = "Số 1 Duy Tân, Cầu Giấy, Hà Nội";
    private static final String DANANG_CITY = "Đà Nẵng";
    private static final String DANANG_ADDRESS = "Số 10 Bạch Đằng, Hải Châu, Đà Nẵng";
    private static final String HCM_CITY = "Hồ Chí Minh";
    private static final String HCM_ADDRESS = "Số 25 Nguyễn Huệ, Quận 1, Hồ Chí Minh";

    // Tên thành phố của JD mẫu -> mã tỉnh trong provinces.json (seeder không đọc danh mục để giữ đơn giản).
    private static final Map<String, String> PROVINCE_CODE_BY_CITY = Map.of(
            HANOI_CITY, "HA_NOI", DANANG_CITY, "DA_NANG", HCM_CITY, "HO_CHI_MINH");

    // UUID kỹ năng cố định của profile-service (V2__skill_catalog.sql, mã đã đổi tên ở V4); seeder không gọi profile-service.
    private static final UUID JAVA = skill(1);
    private static final UUID SPRING_BOOT = skill(2);
    private static final UUID SQL = skill(3);
    private static final UUID GIT = skill(4);
    private static final UUID REST_API = skill(5);
    private static final UUID HTML_CSS = skill(6);
    private static final UUID JAVASCRIPT = skill(7);
    private static final UUID REACTJS = skill(9);
    private static final UUID AGILE = skill(10);
    private static final UUID DOCKER = skill(11);
    private static final UUID OOP = skill(13);
    private static final UUID TESTING = skill(15);
    private static final UUID COMMUNICATION = skill(18);

    private final CompanyRepository companyRepository;
    private final CompanyHrRepository companyHrRepository;
    private final CompanyBranchRepository companyBranchRepository;
    private final JobRepository jobRepository;
    private final JobSkillRepository jobSkillRepository;
    private final JobProvinceRepository jobProvinceRepository;
    private final Map<UUID, List<String>> provincesByJobId = new java.util.HashMap<>();
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;

    @Override
    public void run(ApplicationArguments args) {
        company(COMPANY_A_ID, "Công ty A", "0101234567", "Phần mềm", "51-200", "Hà Nội", CompanyStatus.ACTIVE);
        company(COMPANY_B_ID, "Công ty B", "0109876543210", "Thương mại điện tử", "201-1000", "Hồ Chí Minh",
                CompanyStatus.ACTIVE);
        company(COMPANY_C_ID, "Công ty C (đã khoá)", "0105555555", "Dịch vụ CNTT", "1-50", "Hà Nội",
                CompanyStatus.LOCKED);
        link(HR1_ID, COMPANY_A_ID);
        link(HR_NEW_ID, COMPANY_A_ID);
        link(HR2_ID, COMPANY_B_ID);
        seedBranches();
        seedJobs();
    }

    private void company(UUID id, String name, String taxCode, String industry, String size, String city,
                         CompanyStatus status) {
        if (companyRepository.existsById(id)) {
            return;
        }
        Company company = new Company();
        company.setId(id);
        company.setName(name);
        company.setTaxCode(taxCode);
        company.setIndustry(industry);
        company.setSize(size);
        company.setCity(city);
        company.setStatus(status);
        company.setCreatedBy(STAFF1_ID);
        companyRepository.save(company);
        log.info("Đã tạo công ty mẫu {}", name);
    }

    private void link(UUID userId, UUID companyId) {
        if (companyHrRepository.existsById(userId)) {
            return;
        }
        companyHrRepository.save(new CompanyHr(userId, companyId));
    }

    private void seedBranches() {
        branch(BRANCH_HANOI_ID, "Trụ sở Hà Nội", HANOI_CITY, "HA_NOI", HANOI_ADDRESS, BranchStatus.ACTIVE);
        branch(BRANCH_DANANG_ID, "Chi nhánh Đà Nẵng", DANANG_CITY, "DA_NANG", DANANG_ADDRESS,
                BranchStatus.ACTIVE);
        branch(BRANCH_HCM_CLOSED_ID, "Chi nhánh Hồ Chí Minh (tạm đóng)", HCM_CITY, "HO_CHI_MINH", HCM_ADDRESS,
                BranchStatus.INACTIVE);
    }

    private void branch(UUID id, String name, String city, String provinceCode, String address,
            BranchStatus status) {
        if (companyBranchRepository.existsById(id)) {
            return;
        }
        CompanyBranch branch = new CompanyBranch();
        branch.setId(id);
        branch.setCompanyId(COMPANY_A_ID);
        branch.setName(name);
        branch.setCity(city);
        branch.setProvinceCode(provinceCode);
        branch.setAddress(address);
        branch.setStatus(status);
        companyBranchRepository.save(branch);
        log.info("Đã tạo chi nhánh mẫu {}", name);
    }

    private static UUID branchId(int n) {
        return UUID.fromString(String.format("00000000-0000-0000-0005-%012d", n));
    }

    /** Gắn JD vào chi nhánh và đặt luôn thành phố, địa chỉ của chi nhánh để snapshot không thể lệch. */
    private Job onBranch(Job job, UUID branchId, String city, String address) {
        job.setBranchId(branchId);
        job.setCity(city);
        job.setAddress(address);
        return job;
    }

    private static UUID skill(int n) {
        return UUID.fromString(String.format("00000000-0000-0000-0001-%012d", n));
    }

    private static UUID jobId(int n) {
        return UUID.fromString(String.format("00000000-0000-0000-0003-%012d", n));
    }

    /**
     * Tổng 16 JD của Công ty A (10 JD), Công ty B (5 JD) và Công ty C (1 JD); deadline tính theo đồng hồ để seed không
     * trôi hạn theo thời gian. JD1–JD9 giữ nguyên (Công ty A đủ 5 trạng thái + 2 JD APPROVED mẫu DN-06; Công ty B có
     * JD8 APPROVED, JD9 PENDING). JD10–JD16 do DN-04 thêm: JD10 hết hạn và JD11 thuộc Công ty C bị khoá nhằm minh hoạ
     * JD không được hiện ở /public/jobs, cùng 5 JD APPROVED đa dạng thành phố, cấp bậc, kỹ năng (JD12–JD16).
     */
    private void seedJobs() {
        LocalDate today = JobRules.today(clock);
        Job junior = job(1, "Junior Backend Developer (Java/Spring Boot)", JobLevel.JUNIOR, JobType.FULLTIME,
                JobStatus.REJECTED, today.plusDays(45));
        junior.setRejectReason("Mức lương chưa rõ đơn vị, phần quyền lợi còn sơ sài.");
        onBranch(junior, BRANCH_HANOI_ID, HANOI_CITY, HANOI_ADDRESS);
        saveJob(junior, List.of(
                new JobSkill(null, JAVA, true, 70), new JobSkill(null, OOP, true, 70),
                new JobSkill(null, SPRING_BOOT, true, 40), new JobSkill(null, SQL, true, 40),
                new JobSkill(null, REST_API, true, 40), new JobSkill(null, GIT, true, 70),
                new JobSkill(null, DOCKER, false, 40), new JobSkill(null, COMMUNICATION, false, 40),
                new JobSkill(null, AGILE, false, 20)));

        saveJob(onBranch(job(2, "Fresher ReactJS", JobLevel.FRESHER, JobType.FULLTIME, JobStatus.PENDING,
                today.plusDays(45)), BRANCH_HANOI_ID, HANOI_CITY, HANOI_ADDRESS), List.of(
                new JobSkill(null, REACTJS, true, 40), new JobSkill(null, JAVASCRIPT, true, 40),
                new JobSkill(null, HTML_CSS, true, 40)));

        saveJob(onBranch(job(3, "Thực tập sinh Tester", JobLevel.INTERN, JobType.INTERNSHIP, JobStatus.APPROVED,
                today.plusDays(45)), BRANCH_HANOI_ID, HANOI_CITY, HANOI_ADDRESS),
                List.of(new JobSkill(null, TESTING, true, 40)));

        saveJob(onBranch(job(4, "Middle Java Developer", JobLevel.MIDDLE, JobType.FULLTIME, JobStatus.DRAFT, null),
                BRANCH_HCM_CLOSED_ID, HCM_CITY, HCM_ADDRESS), List.of());

        saveJob(job(5, "Senior DevOps", JobLevel.SENIOR, JobType.FULLTIME, JobStatus.CLOSED,
                today.minusDays(10)), List.of());

        // JD6/JD7: hai JD APPROVED để tái hiện ba ví dụ tính tay điểm phù hợp của DN-06.
        saveJob(onBranch(job(6, "Backend Developer Java (mẫu DN-06)", JobLevel.JUNIOR, JobType.FULLTIME,
                JobStatus.APPROVED, today.plusDays(45)), BRANCH_HANOI_ID, HANOI_CITY, HANOI_ADDRESS), List.of(
                new JobSkill(null, JAVA, true, 80), new JobSkill(null, SPRING_BOOT, true, 70),
                new JobSkill(null, SQL, true, 90), new JobSkill(null, DOCKER, false, 50),
                new JobSkill(null, COMMUNICATION, false, 60), new JobSkill(null, GIT, false, 60)));

        saveJob(onBranch(job(7, "Fresher Java (mẫu DN-06)", JobLevel.FRESHER, JobType.FULLTIME, JobStatus.APPROVED,
                today.plusDays(45)), BRANCH_HANOI_ID, HANOI_CITY, HANOI_ADDRESS), List.of(
                new JobSkill(null, JAVA, true, 60), new JobSkill(null, SQL, true, 60),
                new JobSkill(null, GIT, true, 60)));

        // JD8/JD9 của Công ty B: một JD đã duyệt (hiện cho ứng viên) và một JD chờ duyệt (cho cán bộ thử duyệt).
        saveJob(job(8, COMPANY_B_ID, HR2_ID, "Thực tập sinh Marketing", JobLevel.INTERN, JobType.INTERNSHIP,
                JobStatus.APPROVED, today.plusDays(45)), List.of(new JobSkill(null, COMMUNICATION, true, 40)));

        saveJob(job(9, COMPANY_B_ID, HR2_ID, "Nhân viên vận hành sàn TMĐT", JobLevel.JUNIOR, JobType.FULLTIME,
                JobStatus.PENDING, today.plusDays(45)), List.of(new JobSkill(null, COMMUNICATION, true, 40)));

        seedDn04Jobs(today);
    }

    private void seedDn04Jobs(LocalDate today) {
        saveJob(job(10, "Backend Developer Java (đã hết hạn, mẫu DN-04)", JobLevel.JUNIOR, JobType.FULLTIME,
                JobStatus.APPROVED, today.minusDays(3)), List.of(
                new JobSkill(null, JAVA, true, 60), new JobSkill(null, SQL, true, 60)));

        saveJob(job(11, COMPANY_C_ID, STAFF1_ID, "Kỹ sư phần mềm Java (công ty bị khoá, mẫu DN-04)", JobLevel.MIDDLE,
                JobType.FULLTIME, JobStatus.APPROVED, today.plusDays(45)), List.of(
                new JobSkill(null, JAVA, true, 60), new JobSkill(null, SPRING_BOOT, true, 50)));

        saveJob(onBranch(located(job(12, "Java Spring Boot Developer (mẫu DN-04)", JobLevel.MIDDLE, JobType.FULLTIME,
                        JobStatus.APPROVED, today.plusDays(45)), HANOI_CITY, HANOI_ADDRESS,
                WorkMode.HYBRID, 22_000_000L, 35_000_000L), BRANCH_HANOI_ID, HANOI_CITY, HANOI_ADDRESS), List.of(
                new JobSkill(null, JAVA, true, 70), new JobSkill(null, SPRING_BOOT, true, 60),
                new JobSkill(null, SQL, true, 60), new JobSkill(null, GIT, false, 50),
                new JobSkill(null, DOCKER, false, 40)));

        saveJob(onBranch(located(job(13, "Fullstack Java và React (mẫu DN-04)", JobLevel.JUNIOR, JobType.FULLTIME,
                        JobStatus.APPROVED, today.plusDays(45)), DANANG_CITY, DANANG_ADDRESS,
                WorkMode.REMOTE, 15_000_000L, 25_000_000L), BRANCH_DANANG_ID, DANANG_CITY, DANANG_ADDRESS), List.of(
                new JobSkill(null, JAVA, true, 60), new JobSkill(null, REACTJS, true, 60),
                new JobSkill(null, JAVASCRIPT, false, 50), new JobSkill(null, GIT, false, 50)));

        saveJob(located(job(14, COMPANY_B_ID, HR2_ID, "Lập trình viên Frontend ReactJS (mẫu DN-04)", JobLevel.JUNIOR,
                        JobType.FULLTIME, JobStatus.APPROVED, today.plusDays(45)), "Hồ Chí Minh",
                "Số 25 Nguyễn Huệ, Quận 1, Hồ Chí Minh", WorkMode.ONSITE, 12_000_000L, 22_000_000L), List.of(
                new JobSkill(null, REACTJS, true, 70), new JobSkill(null, JAVASCRIPT, true, 70),
                new JobSkill(null, HTML_CSS, true, 60), new JobSkill(null, GIT, false, 50)));

        saveJob(located(job(15, COMPANY_B_ID, HR2_ID, "Kỹ sư DevOps Docker (mẫu DN-04)", JobLevel.SENIOR,
                        JobType.FULLTIME, JobStatus.APPROVED, today.plusDays(45)), "Hồ Chí Minh",
                "Số 25 Nguyễn Huệ, Quận 1, Hồ Chí Minh", WorkMode.REMOTE, 35_000_000L, 50_000_000L), List.of(
                new JobSkill(null, DOCKER, true, 70), new JobSkill(null, GIT, true, 60),
                new JobSkill(null, COMMUNICATION, false, 50), new JobSkill(null, REST_API, false, 40)));

        saveJob(located(job(16, COMPANY_B_ID, HR2_ID, "Chuyên viên dữ liệu SQL (mẫu DN-04)", JobLevel.MIDDLE,
                        JobType.FULLTIME, JobStatus.APPROVED, today.plusDays(45)), "Đà Nẵng",
                "Số 10 Bạch Đằng, Hải Châu, Đà Nẵng", WorkMode.HYBRID, 18_000_000L, 28_000_000L), List.of(
                new JobSkill(null, SQL, true, 70), new JobSkill(null, COMMUNICATION, false, 50),
                new JobSkill(null, GIT, false, 40)));

        // JD17: tuyển ở hai tỉnh (Hà Nội + Đà Nẵng), không gắn chi nhánh.
        saveJob(multiProvince(job(17, "Kỹ sư phần mềm làm việc tại Hà Nội hoặc Đà Nẵng (mẫu UI-02)", JobLevel.MIDDLE,
                JobType.FULLTIME, JobStatus.APPROVED, today.plusDays(45)), HANOI_CITY, DANANG_CITY),
                List.of(new JobSkill(null, JAVA, true, 60), new JobSkill(null, SQL, false, 50)));
    }

    /**
     * JD mẫu tuyển nhiều tỉnh: city là tên các tỉnh nối ", " theo thứ tự danh mục, mỗi tỉnh một dòng job_provinces
     * (saveJob thấy JD đã có tỉnh thì không suy lại từ city).
     */
    private Job multiProvince(Job job, String... cities) {
        job.setCity(String.join(", ", cities));
        job.setAddress(null);
        provincesByJobId.put(job.getId(), java.util.Arrays.stream(cities)
                .map(PROVINCE_CODE_BY_CITY::get).toList());
        return job;
    }

    private Job located(Job job, String city, String address, WorkMode mode, long salaryMin, long salaryMax) {
        job.setCity(city);
        job.setAddress(address);
        job.setWorkMode(mode);
        job.setSalaryMin(salaryMin);
        job.setSalaryMax(salaryMax);
        return job;
    }

    private Job job(int n, String title, JobLevel level, JobType type, JobStatus status, LocalDate deadline) {
        return job(n, COMPANY_A_ID, HR1_ID, title, level, type, status, deadline);
    }

    private Job job(int n, UUID companyId, UUID createdBy, String title, JobLevel level, JobType type,
                    JobStatus status, LocalDate deadline) {
        Job job = new Job();
        job.setId(jobId(n));
        job.setCompanyId(companyId);
        job.setTitle(title);
        job.setPosition(title);
        job.setLevel(level);
        job.setType(type);
        job.setQuantity(2);
        job.setCity("Hà Nội");
        job.setAddress("Số 1 Duy Tân, Cầu Giấy, Hà Nội");
        job.setWorkMode(WorkMode.HYBRID);
        job.setSalaryMin(10_000_000L);
        job.setSalaryMax(20_000_000L);
        job.setDescription("Mô tả công việc mẫu cho vị trí " + title + ".");
        job.setRequirements("Yêu cầu mẫu cho vị trí " + title + ".");
        job.setBenefits("Quyền lợi mẫu cho vị trí " + title + ".");
        job.setDeadline(deadline);
        job.setStatus(status);
        job.setCreatedBy(createdBy);
        if (status == JobStatus.APPROVED || status == JobStatus.REJECTED || status == JobStatus.CLOSED) {
            job.setReviewedAt(clock.instant());
        }
        return job;
    }

    /**
     * Lưu JD và kỹ năng của nó trong một transaction: lỗi giữa chừng không để lại JD thiếu kỹ năng
     * (lần chạy sau thấy JD đã có sẽ bỏ qua, không bao giờ bù kỹ năng). Dùng TransactionTemplate vì
     * @Transactional trên method private/gọi nội bộ không có tác dụng.
     */
    private void saveJob(Job job, List<JobSkill> skills) {
        transactionTemplate.executeWithoutResult(status -> {
            if (jobRepository.existsById(job.getId())) {
                return;
            }
            jobRepository.save(job);
            for (JobSkill s : skills) {
                s.setJobId(job.getId());
                jobSkillRepository.save(s);
            }
            attachProvinces(job);
            log.info("Đã tạo JD mẫu {}", job.getTitle());
        });
    }

    /** Gắn tỉnh cho JD vừa lưu: dùng danh sách đặt sẵn (JD nhiều tỉnh), không thì suy từ city theo bảng tĩnh. */
    private void attachProvinces(Job job) {
        List<String> codes = provincesByJobId.get(job.getId());
        if (codes == null) {
            String code = PROVINCE_CODE_BY_CITY.get(job.getCity());
            if (code == null) {
                log.warn("JD mẫu {} có thành phố {} ngoài bảng tỉnh, không gắn tỉnh", job.getTitle(), job.getCity());
                return;
            }
            codes = List.of(code);
        }
        if (!jobProvinceRepository.findByJobId(job.getId()).isEmpty()) {
            return;
        }
        for (String code : codes) {
            jobProvinceRepository.save(new JobProvince(job.getId(), code));
        }
    }
}
