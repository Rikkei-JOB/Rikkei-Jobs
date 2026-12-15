package com.rikkei.jobs.company.support;

import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.company.entity.BranchStatus;
import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyBranch;
import com.rikkei.jobs.company.entity.CompanyHr;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.entity.Job;
import com.rikkei.jobs.company.entity.JobProvince;
import com.rikkei.jobs.company.entity.JobStatus;
import com.rikkei.jobs.company.repository.CompanyBranchRepository;
import com.rikkei.jobs.company.repository.JobProvinceRepository;
import com.rikkei.jobs.company.repository.JobRepository;
import com.rikkei.jobs.company.repository.JobSkillRepository;
import com.rikkei.jobs.company.repository.JobViewRepository;
import com.rikkei.jobs.company.repository.CompanyHrRepository;
import com.rikkei.jobs.company.repository.CompanyRepository;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import com.rikkei.jobs.company.client.ApplicationClient;
import com.rikkei.jobs.company.client.IdentityClient;
import com.rikkei.jobs.company.client.ProfileSkillClient;
import com.rikkei.jobs.company.client.ApplicationStatsClient;
import com.rikkei.jobs.company.client.InvitationClient;
import com.rikkei.jobs.company.client.PublicCandidateClient;
import com.rikkei.jobs.company.repository.MatchScoreRepository;
import com.rikkei.jobs.company.repository.CompanyActionRepository;
import com.rikkei.jobs.company.client.SkillCatalogClient;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** Nền chung cho test API của company-service: H2 (MODE=PostgreSQL) với schema company, JWT thật. */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:company;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "app.jwt.secret=test_secret_test_secret_test_secret_test_secret",
    "app.dev-data.enabled=false",
    "app.jobs.auto-close.enabled=false",
    // NT-16: mỗi lần tìm đều hỏi lại "ai thay đổi", để thay đổi khai báo trong test có hiệu lực ngay.
    "app.search.sync-interval=0s",
    "app.search.sync-async=false",
    // Test gọi tác vụ tính sẵn trực tiếp khi cần, không để nó chạy theo lịch xen vào test khác.
    "app.search.warm-enabled=false"
})
@AutoConfigureMockMvc
public abstract class CompanyApiTestSupport {

    protected static final UUID HR1 = UUID.fromString("00000000-0000-0000-0001-000000000001");
    protected static final UUID HR2 = UUID.fromString("00000000-0000-0000-0001-000000000002");

    private static final Path UPLOAD_DIR = createUploadDir();

    @Autowired protected MockMvc mvc;
    @Autowired protected JwtUtils jwt;
    @Autowired protected CompanyRepository companies;
    @Autowired protected CompanyBranchRepository companyBranches;
    @Autowired protected CompanyHrRepository companyHrs;
    @Autowired protected JobRepository jobs;
    @Autowired protected JobSkillRepository jobSkills;
    @Autowired protected JobProvinceRepository jobProvinces;
    @Autowired protected JobViewRepository jobViews;
    @Autowired protected MatchScoreRepository matchScores;
    @Autowired protected CompanyActionRepository companyActions;
    @MockBean protected IdentityClient identity;
    @MockBean protected SkillCatalogClient skillCatalog;
    @MockBean protected ProfileSkillClient profileSkills;
    @MockBean protected ApplicationClient applications;
    @MockBean protected PublicCandidateClient publicCandidates;
    @MockBean protected InvitationClient invitations;
    @MockBean protected ApplicationStatsClient applicationStats;
    @Autowired protected org.springframework.jdbc.core.JdbcTemplate jdbc;

    @DynamicPropertySource
    static void uploadDir(DynamicPropertyRegistry registry) {
        registry.add("app.upload.dir", UPLOAD_DIR::toString);
    }

    private static Path createUploadDir() {
        try {
            return Files.createTempDirectory("company-uploads");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @BeforeEach
    void cleanTables() {
        // DN-03: mặc định profile-service không trả ứng viên nào, test nào cần thì tự khai báo.
        org.mockito.Mockito.when(publicCandidates.search(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString()))
            .thenReturn(new PublicCandidateClient.Result(java.util.List.of(), false));
        // NT-16: bản sao ứng viên lấy qua changes(); mặc định trả đúng tập ứng viên mà test khai báo qua search(),
        // nên test DN-03 khai báo ứng viên như cũ mà vẫn đi qua bản sao, bộ đệm match_scores và truy vấn SQL thật.
        org.mockito.Mockito.when(publicCandidates.changes(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString()))
            .thenAnswer(call -> changesFromSearch(call.getArgument(2)));
        // Mặc định recruitment không chặn ai; test nào cần chặn thì tự khai báo.
        org.mockito.Mockito.when(invitations.invitability(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyString()))
            .thenReturn(new InvitationClient.InvitabilityResult(java.util.Map.of(), false));
        jdbc.update("delete from company.candidate_index_skills");
        jdbc.update("delete from company.candidate_index");
        jdbc.update("delete from company.candidate_sync_state");
        matchScores.deleteAll();
        companyActions.deleteAll();
        jobSkills.deleteAll();
        jobViews.deleteAll();
        jobs.deleteAll();
        companyBranches.deleteAll();
        companyHrs.deleteAll();
        companies.deleteAll();
    }

    /** Mọi ứng viên search() đang trả về đều là "vừa thay đổi và đang công khai". */
    protected PublicCandidateClient.Changes changesFromSearch(String authorization) {
        java.time.Instant now = java.time.Instant.now();
        return new PublicCandidateClient.Changes(publicCandidates.search(java.util.Set.of(), java.util.Set.of(),
                authorization).items().stream()
            .map(c -> new PublicCandidateClient.Change(c.userId(), now, true, c.fullName(), c.avatarUrl(), c.headline(),
                c.program(), c.className(), c.verifiedScores()))
            .toList(), false);
    }

    protected String token(Role role) {
        return token(UUID.randomUUID(), role);
    }

    protected String token(UUID userId, Role role) {
        return jwt.generateJwtToken(userId, role, null);
    }

    protected Company saveCompany(String taxCode, CompanyStatus status) {
        Company company = new Company();
        company.setName("Công ty " + taxCode);
        company.setTaxCode(taxCode);
        company.setStatus(status);
        company.setCreatedBy(UUID.randomUUID());
        return companies.save(company);
    }

    protected Job saveJob(UUID companyId, JobStatus status) {
        Job job = new Job();
        job.setCompanyId(companyId);
        job.setTitle("JD mẫu");
        job.setStatus(status);
        job.setCreatedBy(UUID.randomUUID());
        return jobs.save(job);
    }

    /** Gắn các tỉnh (theo mã danh mục) cho một JD đã lưu, để JD dựng bằng entity qua được kiểm tra gửi duyệt. */
    protected void saveJobProvinces(UUID jobId, String... codes) {
        for (String code : codes) {
            jobProvinces.save(new JobProvince(jobId, code));
        }
    }

    protected void linkHr(UUID userId, UUID companyId) {
        companyHrs.save(new CompanyHr(userId, companyId));
    }

    /** Lưu một chi nhánh cho công ty (helper dùng chung cho các test cần chi nhánh). */
    protected CompanyBranch saveBranch(UUID companyId, String name, String city, String address, BranchStatus status) {
        CompanyBranch branch = new CompanyBranch();
        branch.setCompanyId(companyId);
        branch.setName(name);
        branch.setCity(city);
        branch.setAddress(address);
        branch.setStatus(status);
        return companyBranches.save(branch);
    }

    /** Như trên nhưng có thêm mã tỉnh/thành của chi nhánh (null = chưa gán tỉnh). */
    protected CompanyBranch saveBranch(UUID companyId, String name, String city, String address,
                                       BranchStatus status, String provinceCode) {
        CompanyBranch branch = new CompanyBranch();
        branch.setCompanyId(companyId);
        branch.setName(name);
        branch.setCity(city);
        branch.setAddress(address);
        branch.setStatus(status);
        branch.setProvinceCode(provinceCode);
        return companyBranches.save(branch);
    }
}
