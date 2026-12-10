package com.rikkei.jobs.company.nt08;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.common.nt08.Nt08Security;
import com.rikkei.jobs.company.client.CatalogSkill;
import com.rikkei.jobs.company.client.PublicCandidateClient;
import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.entity.Job;
import com.rikkei.jobs.company.entity.JobSkill;
import com.rikkei.jobs.company.entity.JobStatus;
import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

/**
 * NT-08 · company-service (doanh nghiệp, JD, tìm ứng viên, xuất Excel).
 * Kiểm quyền 403/404, token xấu 401, không lộ liên hệ, SQL injection, XSS, upload logo, ràng buộc DB.
 */
@Tag(Nt08Security.TAG)
class Nt08CompanySecurityTest extends CompanyApiTestSupport {

    private static final UUID JAVA = UUID.fromString("00000000-0000-0000-0008-000000000001");
    private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private Company companyA;
    private Job jobA;
    private Job jobB;

    @BeforeEach
    void seed() {
        companyA = saveCompany("0800000001", CompanyStatus.ACTIVE);
        Company companyB = saveCompany("0800000002", CompanyStatus.ACTIVE);
        linkHr(HR1, companyA.getId());
        linkHr(HR2, companyB.getId());
        jobA = saveJob(companyA.getId(), JobStatus.APPROVED);
        jobB = saveJob(companyB.getId(), JobStatus.APPROVED);
        JobSkill skill = new JobSkill();
        skill.setJobId(jobA.getId());
        skill.setSkillId(JAVA);
        skill.setRequired(true);
        skill.setMinScore(50);
        jobSkills.save(skill);
        when(skillCatalog.skills(anyString())).thenReturn(List.of(new CatalogSkill(JAVA, "JAVA", "Java")));
        when(publicCandidates.search(any(), any(), anyString())).thenReturn(new PublicCandidateClient.Result(List.of(
            candidate("Nguyễn Văn An", 90), candidate("Trần Thị Bình", 70), candidate("=HYPERLINK(\"http://evil.test\",\"Lê Văn Cường\")", 40)), false));
    }

    private PublicCandidateClient.Candidate candidate(String name, int java) {
        return new PublicCandidateClient.Candidate(UUID.randomUUID(), name, null, "Fresher Java", "IOC", "K62",
            Map.of(JAVA, BigDecimal.valueOf(java)));
    }

    private String bearer(UUID user, Role role) {
        return "Bearer " + token(user, role);
    }

    private ResultActions call(HttpMethod method, String url, String authorization) throws Exception {
        var builder = request(method, url).contentType("application/json").content("{}");
        if (authorization != null) {
            builder.header("Authorization", authorization);
        }
        return mvc.perform(builder);
    }

    // ---------- Tham số rác: luôn 4xx, không bao giờ 500 ----------

    @Test
    void malformedInputNeverCauses500() throws Exception {
        String job = jobA.getId().toString();
        String longText = "a".repeat(10_000);
        Map<String, String> cases = new java.util.LinkedHashMap<>();
        cases.put("/jobs/" + job + "/candidates?page=0", bearer(HR1, Role.HR));
        cases.put("/jobs/" + job + "/candidates?size=100000", bearer(HR1, Role.HR));
        cases.put("/jobs/" + job + "/candidates?minScore=abc", bearer(HR1, Role.HR));
        cases.put("/jobs/" + job + "/candidates?skillIds=khong-phai-uuid", bearer(HR1, Role.HR));
        cases.put("/jobs/khong-phai-uuid/candidates", bearer(HR1, Role.HR));
        cases.put("/jobs/" + job + "/shortlist?page=-1", bearer(HR1, Role.HR));
        cases.put("/jobs/" + job + "/shortlist?size=0", bearer(HR1, Role.HR));
        cases.put("/companies/me/jobs?size=100000", bearer(HR1, Role.HR));
        cases.put("/companies/me/jobs?status=HACKED", bearer(HR1, Role.HR));
        cases.put("/public/jobs?page=0", null);
        cases.put("/public/jobs?size=100000", null);
        cases.put("/public/jobs?level=HACKED", null);
        cases.put("/public/jobs?salaryMin=-1&salaryMax=-5", null);
        cases.put("/public/jobs/khong-phai-uuid", null);
        cases.put("/staff/jobs?page=0", bearer(UUID.randomUUID(), Role.STAFF));
        // page rất lớn đang ra 500: BUG-03, tái hiện ở Nt08CompanyKnownBugsTest.
        cases.put("/staff/companies?status=HACKED", bearer(UUID.randomUUID(), Role.STAFF));
        List<String> failures = new ArrayList<>();
        for (var c : cases.entrySet()) {
            int status = call(HttpMethod.GET, c.getKey(), c.getValue()).andReturn().getResponse().getStatus();
            if (status >= 500) failures.add(c.getKey() + " → " + status);
        }
        int longQ = call(HttpMethod.GET, "/jobs/" + job + "/candidates?q=" + longText, bearer(HR1, Role.HR))
            .andReturn().getResponse().getStatus();
        if (longQ >= 500) failures.add("q dài 10.000 ký tự → " + longQ);
        assertThat(failures).as("tham số sai phải trả 4xx").isEmpty();
    }

    // ---------- Kiểm quyền: sai vai trò → 403 ----------

    static Stream<Arguments> wrongRole() {
        return Stream.of(
            Arguments.of(Role.CANDIDATE, HttpMethod.GET, "/companies/me/jobs"),
            Arguments.of(Role.MENTOR, HttpMethod.GET, "/jobs/{job}/candidates"),
            Arguments.of(Role.CANDIDATE, HttpMethod.GET, "/jobs/{job}/candidates/export"),
            Arguments.of(Role.STAFF, HttpMethod.GET, "/companies/me"),
            Arguments.of(Role.HR, HttpMethod.GET, "/staff/companies"),
            Arguments.of(Role.CANDIDATE, HttpMethod.GET, "/staff/jobs"),
            Arguments.of(Role.HR, HttpMethod.GET, "/jobs/matches/me"));
    }

    @ParameterizedTest(name = "{0} {1} {2} → 403")
    @MethodSource("wrongRole")
    void wrongRoleIsForbidden(Role role, HttpMethod method, String url) throws Exception {
        call(method, url.replace("{job}", jobA.getId().toString()), bearer(UUID.randomUUID(), role))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    // ---------- Kiểm quyền: dữ liệu của công ty khác → 404 ----------

    @Test
    void hrCannotReachAnotherCompanysData() throws Exception {
        String hrB = bearer(HR2, Role.HR);
        for (String url : List.of("/jobs/" + jobA.getId(), "/jobs/" + jobA.getId() + "/candidates",
            "/jobs/" + jobA.getId() + "/candidates/export", "/jobs/" + jobA.getId() + "/shortlist",
            "/companies/" + companyA.getId())) {
            call(HttpMethod.GET, url, hrB).andExpect(status().isNotFound());
        }
        // Đối chứng: chủ JD vẫn xem được.
        call(HttpMethod.GET, "/jobs/" + jobB.getId(), hrB).andExpect(status().isOk());
    }

    // ---------- Token xấu → 401 ----------

    static Stream<Arguments> badTokens() {
        return Nt08Security.badTokens(Nt08Security.TEST_SECRET, HR1, Role.HR, null).entrySet().stream()
            .map(e -> Arguments.of(e.getKey(), e.getValue()));
    }

    @ParameterizedTest(name = "token {0} → 401")
    @MethodSource("badTokens")
    void badTokenIsUnauthorized(String kind, String token) throws Exception {
        call(HttpMethod.GET, "/companies/me", "Bearer " + token).andExpect(status().isUnauthorized());
        call(HttpMethod.GET, "/jobs/" + jobA.getId() + "/candidates", "Bearer " + token)
            .andExpect(status().isUnauthorized());
    }

    // ---------- Không lộ liên hệ: tìm kiếm, quan tâm, xuất Excel ----------

    @Test
    void searchAndShortlistNeverExposeContact() throws Exception {
        String hrA = bearer(HR1, Role.HR);
        String search = call(HttpMethod.GET, "/jobs/" + jobA.getId() + "/candidates?size=50", hrA)
            .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(3))
            .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        Nt08Security.assertNoContact(search);

        String firstUser = com.jayway.jsonpath.JsonPath.read(search, "$.items[0].userId");
        mvc.perform(post("/jobs/" + jobA.getId() + "/shortlist/" + firstUser).header("Authorization", hrA))
            .andExpect(status().is2xxSuccessful());
        String shortlist = call(HttpMethod.GET, "/jobs/" + jobA.getId() + "/shortlist", hrA)
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        Nt08Security.assertNoContact(shortlist);
    }

    @Test
    void excelExportHasSameRowsAndNoContact() throws Exception {
        org.mockito.Mockito.clearInvocations(invitations);
        byte[] file = call(HttpMethod.GET, "/jobs/" + jobA.getId() + "/candidates/export",
            bearer(HR1, Role.HR))
            .andExpect(status().isOk())
            .andExpect(header().string("Content-Type", XLSX))
            .andExpect(header().string("X-Export-Rows", "3"))
            .andExpect(header().string("X-Export-Truncated", "false"))
            .andExpect(header().string("Content-Disposition",
                org.hamcrest.Matchers.containsString("ung-vien-" + jobA.getId() + ".xlsx")))
            .andReturn().getResponse().getContentAsByteArray();
        // Cả file chỉ hỏi recruitment một lần (không gọi lại theo từng trang 50).
        org.mockito.Mockito.verify(invitations, org.mockito.Mockito.times(1)).invitability(any(), anyString());

        List<List<String>> rows = readSheet(file);
        List<String> header = rows.get(1);
        assertThat(header).contains("Họ tên", "Điểm khớp", "Kỹ năng đạt");
        assertThat(String.join(" ", header).toLowerCase()).doesNotContain("email", "điện thoại", "phone");
        // Cùng thứ tự với màn tìm: điểm khớp giảm dần.
        String search = call(HttpMethod.GET, "/jobs/" + jobA.getId() + "/candidates?size=50", bearer(HR1, Role.HR))
            .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        List<String> names = com.jayway.jsonpath.JsonPath.read(search, "$.items[*].fullName");
        assertThat(rows).hasSize(2 + names.size());
        assertThat(rows.subList(2, rows.size()).stream().map(row -> row.get(1)).toList()).isEqualTo(names);
        List<String> leaks = new ArrayList<>();
        for (int r = 0; r < rows.size(); r++) {
            for (String cell : rows.get(r)) {
                leaks.addAll(Nt08Security.textLeaks(cell, "dòng " + (r + 1)));
            }
        }
        assertThat(leaks).isEmpty();
        // Tên bắt đầu bằng "=" phải nằm trong ô chữ, Excel không chạy như công thức (CSV/formula injection).
        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(file))) {
            for (Row row : workbook.getSheetAt(0)) {
                for (Cell cell : row) {
                    assertThat(cell.getCellType()).isNotEqualTo(org.apache.poi.ss.usermodel.CellType.FORMULA);
                }
            }
        }
        assertThat(rows.get(rows.size() - 1).get(1)).startsWith("=HYPERLINK(");
    }

    private static List<List<String>> readSheet(byte[] file) throws Exception {
        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(file))) {
            Sheet sheet = workbook.getSheetAt(0);
            List<List<String>> rows = new ArrayList<>();
            for (Row row : sheet) {
                List<String> cells = new ArrayList<>();
                for (Cell cell : row) {
                    cells.add(cell.getCellType() == org.apache.poi.ss.usermodel.CellType.NUMERIC
                        ? String.valueOf((long) cell.getNumericCellValue()) : cell.getStringCellValue());
                }
                rows.add(cells);
            }
            return rows;
        }
    }

    // ---------- SQL injection ở ô tìm kiếm ----------

    @Test
    void sqlInjectionInSearchBoxesIsHarmless() throws Exception {
        long jobsBefore = jobs.count();
        for (String payload : Nt08Security.SQL_INJECTION) {
            call(HttpMethod.GET, "/jobs/" + jobA.getId() + "/candidates?q=" + encode(payload), bearer(HR1, Role.HR))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));
            call(HttpMethod.GET, "/public/jobs?q=" + encode(payload), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));
        }
        assertThat(jobs.count()).isEqualTo(jobsBefore);
    }

    private static String encode(String value) {
        return java.net.URLEncoder.encode(value, java.nio.charset.StandardCharsets.UTF_8);
    }

    // ---------- XSS: lưu nguyên văn, trả JSON không cho trình duyệt đoán kiểu ----------

    @Test
    void xssInJobDescriptionIsStoredAsPlainText() throws Exception {
        jobA.setDescription(Nt08Security.XSS);
        jobs.save(jobA);
        call(HttpMethod.GET, "/public/jobs/" + jobA.getId(), null)
            .andExpect(status().isOk())
            .andExpect(header().string("Content-Type", org.hamcrest.Matchers.startsWith("application/json")))
            .andExpect(header().string("X-Content-Type-Options", "nosniff"))
            .andExpect(jsonPath("$.description").value(Nt08Security.XSS));
    }

    // ---------- Upload logo: sai loại, quá cỡ ----------

    @Test
    void logoUploadRejectsWrongTypeAndOversize() throws Exception {
        String hrA = bearer(HR1, Role.HR);
        byte[] exe = "MZ\u0090\u0000 fake executable".getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
        mvc.perform(multipart("/companies/me/logo")
                .file(new MockMultipartFile("file", "logo.png", "image/png", exe)).header("Authorization", hrA))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_FILE_TYPE"));

        byte[] big = new byte[2 * 1024 * 1024 + 1];
        big[0] = (byte) 0x89; big[1] = 0x50; big[2] = 0x4E; big[3] = 0x47;
        big[4] = 0x0D; big[5] = 0x0A; big[6] = 0x1A; big[7] = 0x0A;
        mvc.perform(multipart("/companies/me/logo")
                .file(new MockMultipartFile("file", "logo.png", "image/png", big)).header("Authorization", hrA))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("FILE_TOO_LARGE"));
    }

    // ---------- Ràng buộc DB ----------

    @Test
    void databaseRejectsInvalidRows() {
        // Khoá ngoại: JD trỏ tới công ty không tồn tại.
        assertThatThrownBy(() -> jdbc.update("insert into company.jobs(id, company_id, title, created_by) "
            + "values (?, ?, 'JD lạc', ?)", UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()))
            .isInstanceOf(DataIntegrityViolationException.class);
        // Unique: trùng mã số thuế.
        assertThatThrownBy(() -> jdbc.update("insert into company.companies(id, name, tax_code, status, created_by) "
            + "values (?, 'Trùng', '0800000001', 'ACTIVE', ?)", UUID.randomUUID(), UUID.randomUUID()))
            .isInstanceOf(DataIntegrityViolationException.class);
        // Not null: JD không có tiêu đề.
        assertThatThrownBy(() -> jdbc.update("insert into company.jobs(id, company_id, title, created_by) "
            + "values (?, ?, null, ?)", UUID.randomUUID(), companyA.getId(), UUID.randomUUID()))
            .isInstanceOf(DataIntegrityViolationException.class);
        // Check: cấp độ ngoài danh sách.
        assertThatThrownBy(() -> jdbc.update("insert into company.jobs(id, company_id, title, level, created_by) "
            + "values (?, ?, 'JD', 'CEO', ?)", UUID.randomUUID(), companyA.getId(), UUID.randomUUID()))
            .isInstanceOf(DataIntegrityViolationException.class);
        // Unique: một ứng viên quan tâm hai lần cùng JD.
        UUID user = UUID.randomUUID();
        jdbc.update("insert into company.shortlists(id, job_id, user_id, created_by, created_at) "
            + "values (?, ?, ?, ?, current_timestamp)", UUID.randomUUID(), jobA.getId(), user, HR1);
        assertThatThrownBy(() -> jdbc.update("insert into company.shortlists(id, job_id, user_id, created_by, created_at) "
            + "values (?, ?, ?, ?, current_timestamp)", UUID.randomUUID(), jobA.getId(), user, HR1))
            .isInstanceOf(DataIntegrityViolationException.class);
    }
}
