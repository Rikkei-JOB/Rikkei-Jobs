package com.rikkei.jobs.learning;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.learning.client.CatalogSkill;
import com.rikkei.jobs.learning.client.SkillCatalogClient;
import com.rikkei.jobs.learning.exception.LearningErrorCode;
import com.rikkei.jobs.learning.exception.LearningException;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/** Kiểm thử tích hợp endpoint {@code GET /staff/upskilling/export} (DT-04 M3). */
@SpringBootTest(properties = "app.jwt.secret=test_secret_test_secret_test_secret_test_secret")
@ActiveProfiles("h2")
@AutoConfigureMockMvc
class UpskillingExportApiTest {

    private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private static final UUID POS_JAVA = UUID.fromString("00000000-0000-0000-0004-000000000001");
    private static final UUID POS_FRONTEND = UUID.fromString("00000000-0000-0000-0004-000000000002");

    private static final UUID S_ALPHA = UUID.fromString("00000000-0000-0000-00f1-000000000001");
    private static final UUID S_ZULU = UUID.fromString("00000000-0000-0000-00f1-000000000002");
    private static final UUID S_BRAVO = UUID.fromString("00000000-0000-0000-00f1-000000000003");

    private static final UUID U_AN = UUID.fromString("00000000-0000-0000-00f2-000000000001");
    private static final UUID U_BINH = UUID.fromString("00000000-0000-0000-00f2-000000000002");
    private static final UUID U_CHI = UUID.fromString("00000000-0000-0000-00f2-000000000003");
    private static final UUID U_DUNG = UUID.fromString("00000000-0000-0000-00f2-000000000004");
    private static final UUID U_EM = UUID.fromString("00000000-0000-0000-00f2-000000000005");

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper mapper;

    @MockBean SkillCatalogClient skillCatalogClient;

    @BeforeEach
    void seed() {
        // Các bảng này dùng chung H2 trong cùng JVM: dọn sạch trước để dữ liệu chỉ gồm phần của test này.
        cleanAll();
        Map<UUID, CatalogSkill> catalog = new LinkedHashMap<>();
        catalog.put(S_ALPHA, new CatalogSkill(S_ALPHA, "ALPHA", "Kỹ năng Alpha"));
        catalog.put(S_ZULU, new CatalogSkill(S_ZULU, "ZULU", "Zulu"));
        catalog.put(S_BRAVO, new CatalogSkill(S_BRAVO, "BRAVO", "Bravo"));
        when(skillCatalogClient.catalog()).thenReturn(catalog);

        // Lớp A: An, Binh, Dung (Dung chưa có mục tiêu). Lớp B: Chi, Em (Em có mục tiêu nhưng chưa có phân tích).
        cohort(U_AN, "An", "CLASS-A", "Java Course");
        cohort(U_BINH, "Binh", "CLASS-A", "Java Course");
        cohort(U_CHI, "Chi", "CLASS-B", "React Course");
        cohort(U_DUNG, "Dung", "CLASS-A", "Java Course");
        cohort(U_EM, "Em", "CLASS-B", "React Course");

        enrollment(U_AN, "LMS-C-JAVA-02", S_ALPHA, "IN_PROGRESS");
        enrollment(U_AN, "LMS-C-GIT-01", S_ZULU, "COMPLETED");
        enrollment(U_BINH, "LMS-C-JAVA-02", S_ALPHA, "ENROLLED");
        enrollment(U_CHI, "LMS-C-REACT-01", S_BRAVO, "COMPLETED");
        enrollment(U_DUNG, "LMS-C-SQL-01", S_BRAVO, "ENROLLED");
        enrollment(U_EM, "LMS-C-REACT-01", S_BRAVO, "IN_PROGRESS");

        target(U_AN, POS_JAVA);
        target(U_BINH, POS_JAVA);
        target(U_CHI, POS_FRONTEND);
        target(U_EM, POS_FRONTEND);

        gap(U_AN, POS_JAVA, S_ALPHA, "30.00");
        gap(U_AN, POS_JAVA, S_ZULU, "10.00");
        gap(U_AN, POS_JAVA, S_BRAVO, "0.00");
        gap(U_BINH, POS_JAVA, S_ALPHA, "20.00");
        gap(U_BINH, POS_JAVA, S_ZULU, "0.00");
        gap(U_CHI, POS_FRONTEND, S_ALPHA, "0.00");
        gap(U_CHI, POS_FRONTEND, S_BRAVO, "5.00");
    }

    @AfterEach
    void cleanUp() {
        // Chạy cả khi test fail, để không để lại hàng nghìn dòng cho test khác.
        cleanAll();
    }

    @Test
    void staffGetsXlsxWithHeadersAndFileName() throws Exception {
        MvcResult result = export("").andExpect(status().isOk()).andReturn();
        String contentType = result.getResponse().getContentType();
        assertTrue(contentType != null && contentType.startsWith(XLSX), "Content-Type: " + contentType);
        String disposition = result.getResponse().getHeader("Content-Disposition");
        assertTrue(disposition != null && disposition.startsWith("attachment"), "Content-Disposition: " + disposition);
        assertTrue(disposition.matches(".*upskilling-\\d{8}\\.xlsx.*"), "Tên file: " + disposition);
        assertEquals("private, no-store", result.getResponse().getHeader("Cache-Control"));
        Sheet sheet = workbook(result).getSheetAt(0);
        assertEquals(String.valueOf(sheet.getLastRowNum()), result.getResponse().getHeader("X-Export-Rows"));
        assertEquals(5, sheet.getLastRowNum());
        List<String> headers = new ArrayList<>();
        for (Cell c : sheet.getRow(0)) {
            headers.add(c.getStringCellValue());
        }
        assertEquals(List.of("Họ tên", "Lớp", "Khoá", "Mục tiêu", "Readiness", "Kỹ năng thiếu", "Khoá học"), headers);
    }

    @Test
    void workbookMatchesListApiForSameFilters() throws Exception {
        List<String> queries = List.of(
                "",
                "?classCode=CLASS-A",
                "?courseName=React Course",
                "?status=COMPLETED",
                "?skillId=" + S_ALPHA,
                "?classCode=CLASS-A&status=ENROLLED");
        for (String query : queries) {
            JsonNode items = mapper.readTree(list(query).getResponse().getContentAsByteArray()).get("items");
            Sheet sheet = workbook(export(query).andExpect(status().isOk()).andReturn()).getSheetAt(0);
            assertEquals(items.size(), sheet.getLastRowNum(), "Số dòng với bộ lọc '" + query + "'");
            for (int i = 0; i < items.size(); i++) {
                JsonNode item = items.get(i);
                Row row = sheet.getRow(i + 1);
                String where = "bộ lọc '" + query + "', dòng " + (i + 1);
                assertEquals(item.get("candidate").get("fullName").asText(), row.getCell(0).getStringCellValue(), where);
                assertEquals(item.get("classCode").asText(), row.getCell(1).getStringCellValue(), where);
                assertEquals(item.get("courseName").asText(), row.getCell(2).getStringCellValue(), where);
                assertEquals(expectedTarget(item.get("target")), row.getCell(3).getStringCellValue(), where);
                if (item.get("readiness").isNull()) {
                    assertEquals("Chưa có phân tích", row.getCell(4).getStringCellValue(), where);
                } else {
                    assertEquals(CellType.NUMERIC, row.getCell(4).getCellType(), where);
                    assertEquals(item.get("readiness").asInt(), (int) row.getCell(4).getNumericCellValue(), where);
                }
                assertEquals(expectedMissing(item.get("missingSkills")), cellText(row, 5), where);
                assertEquals(expectedEnrollments(item.get("enrollments")), cellText(row, 6), where);
            }
        }
    }

    @Test
    void filterByClassCodeExportsOnlyThatClass() throws Exception {
        MvcResult result = export("?classCode=CLASS-B").andExpect(status().isOk()).andReturn();
        Sheet sheet = workbook(result).getSheetAt(0);
        assertEquals("2", result.getResponse().getHeader("X-Export-Rows"));
        assertEquals(2, sheet.getLastRowNum());
        assertEquals("Chi", sheet.getRow(1).getCell(0).getStringCellValue());
        assertEquals("Em", sheet.getRow(2).getCell(0).getStringCellValue());
        assertEquals("CLASS-B", sheet.getRow(1).getCell(1).getStringCellValue());
        assertEquals("CLASS-B", sheet.getRow(2).getCell(1).getStringCellValue());
    }

    @Test
    void candidateWithoutTargetExported() throws Exception {
        Sheet sheet = workbook(export("?classCode=CLASS-A").andExpect(status().isOk()).andReturn()).getSheetAt(0);
        Row dung = sheet.getRow(3);
        assertEquals("Dung", dung.getCell(0).getStringCellValue());
        assertEquals("Chưa đặt mục tiêu", dung.getCell(3).getStringCellValue());
        assertEquals("Chưa có phân tích", dung.getCell(4).getStringCellValue());
        assertEquals("", cellText(dung, 5));
    }

    @Test
    void formulaLikeNameStaysString() throws Exception {
        UUID formulaUser = UUID.fromString("00000000-0000-0000-00f2-0000000000aa");
        cohort(formulaUser, "=1+1", "CLASS-F", "Java Course");
        enrollment(formulaUser, "LMS-C-JAVA-02", S_ALPHA, "ENROLLED");
        Sheet sheet = workbook(export("?classCode=CLASS-F").andExpect(status().isOk()).andReturn()).getSheetAt(0);
        Cell cell = sheet.getRow(1).getCell(0);
        assertEquals(CellType.STRING, cell.getCellType());
        assertEquals("=1+1", cell.getStringCellValue());
    }

    @Test
    void rejectsStatusUnknown400() throws Exception {
        export("?status=DONE").andExpect(status().isBadRequest());
    }

    @Test
    void rejectsSkillIdMalformed400() throws Exception {
        export("?skillId=khong-phai-uuid").andExpect(status().isBadRequest());
    }

    @Test
    void rejectsOver5000With400() throws Exception {
        insertBulk(5001);
        MvcResult result = export("?classCode=BULK")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("5000")))
                .andReturn();
        assertEquals(null, result.getResponse().getHeader("Content-Disposition"));
        assertTrue(result.getResponse().getContentAsByteArray().length < 1000, "Không được trả file");
    }

    @Test
    void exactly5000Allowed() throws Exception {
        insertBulk(5000);
        long start = System.nanoTime();
        MvcResult result = export("?classCode=BULK").andExpect(status().isOk()).andReturn();
        long seconds = (System.nanoTime() - start) / 1_000_000_000L;
        assertEquals("5000", result.getResponse().getHeader("X-Export-Rows"));
        assertEquals(5000, workbook(result).getSheetAt(0).getLastRowNum());
        assertTrue(seconds <= 30, "Xuất 5000 dòng mất " + seconds + " giây");
    }

    @Test
    void hrForbidden403() throws Exception {
        mvc.perform(get("/staff/upskilling/export").header("Authorization", "Bearer " + token(Role.HR, UUID.randomUUID())))
                .andExpect(status().isForbidden());
    }

    @Test
    void candidateForbidden403() throws Exception {
        mvc.perform(get("/staff/upskilling/export").header("Authorization", "Bearer " + token(Role.CANDIDATE, null)))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminForbidden403() throws Exception {
        mvc.perform(get("/staff/upskilling/export").header("Authorization", "Bearer " + token(Role.ADMIN, null)))
                .andExpect(status().isForbidden());
    }

    @Test
    void noTokenUnauthorized401() throws Exception {
        mvc.perform(get("/staff/upskilling/export")).andExpect(status().isUnauthorized());
    }

    @Test
    void catalogDownReturns503() throws Exception {
        when(skillCatalogClient.catalog()).thenThrow(new LearningException(LearningErrorCode.EXTERNAL_UNAVAILABLE));
        export("").andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("EXTERNAL_UNAVAILABLE"));
    }

    // ---- Hàm hỗ trợ ----

    private static String expectedTarget(JsonNode target) {
        if (target == null || target.isNull()) {
            return "Chưa đặt mục tiêu";
        }
        JsonNode name = target.get("name");
        return name != null && !name.isNull() && !name.asText().isBlank() ? name.asText() : "Theo tin tuyển dụng";
    }

    private static String plain(JsonNode number) {
        return new BigDecimal(number.asText()).stripTrailingZeros().toPlainString();
    }

    private static String expectedMissing(JsonNode skills) {
        List<String> parts = new ArrayList<>();
        for (JsonNode s : skills) {
            parts.add(s.get("name").asText() + " (" + plain(s.get("gap")) + ")");
        }
        return parts.stream().collect(Collectors.joining("; "));
    }

    private static String expectedEnrollments(JsonNode enrollments) {
        List<String> parts = new ArrayList<>();
        for (JsonNode e : enrollments) {
            String score = e.get("score") == null || e.get("score").isNull() ? "chưa có điểm" : plain(e.get("score"));
            parts.add(e.get("course").get("name").asText() + " (" + e.get("status").asText() + ", "
                    + e.get("progress").asText() + "%, " + score + ")");
        }
        return parts.stream().collect(Collectors.joining("; "));
    }

    /** Ô trống hoặc chưa tạo đều coi là chuỗi rỗng. */
    private static String cellText(Row row, int column) {
        Cell cell = row.getCell(column);
        return cell == null ? "" : cell.getStringCellValue();
    }

    private XSSFWorkbook workbook(MvcResult result) throws Exception {
        return new XSSFWorkbook(new ByteArrayInputStream(result.getResponse().getContentAsByteArray()));
    }

    private org.springframework.test.web.servlet.ResultActions export(String query) throws Exception {
        return mvc.perform(get("/staff/upskilling/export" + query)
                .header("Authorization", "Bearer " + token(Role.STAFF, null)));
    }

    private MvcResult list(String query) throws Exception {
        String sep = query.isEmpty() ? "?" : "&";
        return mvc.perform(get("/staff/upskilling" + query + sep + "size=100")
                        .header("Authorization", "Bearer " + token(Role.STAFF, null)))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("application/json"))
                .andReturn();
    }

    private String token(Role role, UUID companyId) {
        return jwt.generateJwtToken(UUID.randomUUID(), role, companyId);
    }

    /** Chèn hàng loạt ứng viên lớp BULK, mỗi người một ghi danh, bằng batch JDBC. */
    private void insertBulk(int count) {
        List<Object[]> cohorts = new ArrayList<>(count);
        List<Object[]> enrollments = new ArrayList<>(count);
        Timestamp now = Timestamp.from(OffsetDateTime.now().toInstant());
        for (int i = 0; i < count; i++) {
            UUID userId = UUID.nameUUIDFromBytes(("bulk-" + i).getBytes());
            cohorts.add(new Object[] {userId, String.format("Bulk %05d", i), "BULK", "Bulk Course", now});
            enrollments.add(new Object[] {UUID.randomUUID(), userId, "LMS-C-BULK", S_ALPHA, "ENROLLED", now});
        }
        jdbc.batchUpdate("INSERT INTO learning.candidate_cohorts (user_id, full_name, class_code, course_name, synced_at)"
                + " VALUES (?, ?, ?, ?, ?)", cohorts);
        jdbc.batchUpdate("INSERT INTO learning.enrollments (id, user_id, lms_course_id, skill_id, status, progress, enrolled_at)"
                + " VALUES (?, ?, ?, ?, ?, 0, ?)", enrollments);
    }

    private void cleanAll() {
        jdbc.update("DELETE FROM learning.gap_results");
        jdbc.update("DELETE FROM learning.enrollments");
        jdbc.update("DELETE FROM learning.candidate_targets");
        jdbc.update("DELETE FROM learning.candidate_cohorts");
    }

    private void cohort(UUID userId, String fullName, String classCode, String courseName) {
        jdbc.update("INSERT INTO learning.candidate_cohorts (user_id, full_name, class_code, course_name, synced_at)"
                + " VALUES (?, ?, ?, ?, ?)", userId, fullName, classCode, courseName, OffsetDateTime.now());
    }

    private void enrollment(UUID userId, String lmsCourseId, UUID skillId, String status) {
        jdbc.update("INSERT INTO learning.enrollments (id, user_id, lms_course_id, skill_id, status, progress, enrolled_at)"
                + " VALUES (?, ?, ?, ?, ?, 0, ?)",
                UUID.randomUUID(), userId, lmsCourseId, skillId, status, OffsetDateTime.now());
    }

    private void target(UUID userId, UUID positionId) {
        jdbc.update("INSERT INTO learning.candidate_targets (user_id, position_id, job_id, chosen_at) VALUES (?, ?, NULL, ?)",
                userId, positionId, OffsetDateTime.now());
    }

    private void gap(UUID userId, UUID positionId, UUID skillId, String gap) {
        jdbc.update("INSERT INTO learning.gap_results (user_id, target_type, target_id, skill_id, mandatory, required,"
                + " \"current\", gap, computed_at) VALUES (?, 'POSITION', ?, ?, TRUE, 60, 0, ?, ?)",
                userId, positionId, skillId, new BigDecimal(gap), OffsetDateTime.now());
    }
}
