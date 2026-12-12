package com.rikkei.jobs.learning;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.learning.client.LmsCourse;
import com.rikkei.jobs.learning.client.LmsCourseClient;
import com.rikkei.jobs.learning.client.LmsEnrollment;
import com.rikkei.jobs.learning.client.LmsIdentityClient;
import com.rikkei.jobs.learning.entity.Enrollment;
import com.rikkei.jobs.learning.entity.EnrollmentStatus;
import com.rikkei.jobs.learning.exception.LearningErrorCode;
import com.rikkei.jobs.learning.exception.LearningException;
import com.rikkei.jobs.learning.repository.EnrollmentRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Kiểm thử tích hợp {@code POST/GET /me/enrollments}: kho thật và seed V4 trên H2, LMS và identity là mock. */
@SpringBootTest(properties = "app.jwt.secret=test_secret_test_secret_test_secret_test_secret")
@ActiveProfiles("h2")
@AutoConfigureMockMvc
class EnrollmentApiTest {

    private static final UUID JAVA = skill(1);
    private static final UUID SPRING_BOOT = skill(2);
    private static final UUID SQL = skill(3);
    private static final UUID REST_API = skill(5);
    private static final UUID OOP = skill(13);

    private static final String SPRING = "LMS-C-SPRING-01";
    private static final String LMS_USER = "lms-sv-001";

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired EnrollmentRepository enrollmentRepository;

    @MockBean LmsCourseClient lmsCourseClient;
    @MockBean LmsIdentityClient lmsIdentityClient;

    private final List<UUID> testUserIds = new ArrayList<>();

    @BeforeEach
    void stubLms() {
        when(lmsIdentityClient.lmsUserId(any())).thenReturn(LMS_USER);
        when(lmsCourseClient.enroll(LMS_USER, SPRING))
                .thenReturn(new LmsEnrollment(LMS_USER, SPRING, 0, null, "ENROLLED", Instant.now()));
    }

    @AfterEach
    void cleanUp() {
        for (UUID id : testUserIds) {
            enrollmentRepository.deleteAll(enrollmentRepository.findByUserIdOrderByEnrolledAtDesc(id));
        }
    }

    // ---- POST ----

    @Test
    void ghiDanhThanhCong() throws Exception {
        UUID userId = newUserId();

        doPost(userId, body(SPRING, REST_API))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ENROLLED"))
                .andExpect(jsonPath("$.progress").value(0))
                .andExpect(jsonPath("$.score").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.skillId").value(REST_API.toString()))
                .andExpect(jsonPath("$.lmsCourseId").value(SPRING))
                .andExpect(jsonPath("$.courseName").isNotEmpty())
                .andExpect(jsonPath("$.evidenceSynced").value(false));

        org.junit.jupiter.api.Assertions.assertEquals(
                1, enrollmentRepository.findByUserIdOrderByEnrolledAtDesc(userId).size());
    }

    @Test
    void ghiDanhLanHaiLa409() throws Exception {
        UUID userId = newUserId();
        doPost(userId, body(SPRING, REST_API)).andExpect(status().isCreated());

        doPost(userId, body(SPRING, REST_API))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_ENROLLED"));

        verify(lmsCourseClient, times(1)).enroll(LMS_USER, SPRING);
    }

    @Test
    void cungKhoaKhacKyNangLa409() throws Exception {
        UUID userId = newUserId();
        doPost(userId, body(SPRING, REST_API)).andExpect(status().isCreated());

        doPost(userId, body(SPRING, SPRING_BOOT))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_ENROLLED"));

        verify(lmsCourseClient, times(1)).enroll(LMS_USER, SPRING);
    }

    @Test
    void lmsKhongKhaDungLa503VaKhongLuuDong() throws Exception {
        UUID userId = newUserId();
        when(lmsCourseClient.enroll(LMS_USER, SPRING))
                .thenThrow(new LearningException(LearningErrorCode.EXTERNAL_UNAVAILABLE));

        doPost(userId, body(SPRING, REST_API))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("EXTERNAL_UNAVAILABLE"));

        assertNoRows(userId);
    }

    @Test
    void lmsBaoDaGhiDanhLa409VaKhongLuuDong() throws Exception {
        UUID userId = newUserId();
        when(lmsCourseClient.enroll(LMS_USER, SPRING))
                .thenThrow(new LearningException(LearningErrorCode.ALREADY_ENROLLED));

        doPost(userId, body(SPRING, REST_API))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_ENROLLED"));

        assertNoRows(userId);
    }

    @Test
    void lmsBaoDaGhiDanhNhungLietKeKhoa_hoiPhuc201() throws Exception {
        UUID userId = newUserId();
        // LMS đã có ghi danh (409) mà bảng ta chưa có: hồi phục bằng cách lấy lại từ danh sách ghi danh LMS.
        when(lmsCourseClient.enroll(LMS_USER, SPRING))
                .thenThrow(new LearningException(LearningErrorCode.ALREADY_ENROLLED));
        when(lmsCourseClient.enrollments(LMS_USER)).thenReturn(List.of(
                new LmsEnrollment(LMS_USER, SPRING, 100, new java.math.BigDecimal("8"), "COMPLETED", Instant.now())));

        doPost(userId, body(SPRING, REST_API))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.progress").value(100))
                .andExpect(jsonPath("$.lmsCourseId").value(SPRING))
                .andExpect(jsonPath("$.evidenceSynced").value(false));

        List<Enrollment> rows = enrollmentRepository.findByUserIdOrderByEnrolledAtDesc(userId);
        org.junit.jupiter.api.Assertions.assertEquals(1, rows.size());
        org.junit.jupiter.api.Assertions.assertEquals(
                0, rows.get(0).getScore().compareTo(new java.math.BigDecimal("80.00")));
    }

    @Test
    void lmsKhongCoKhoaLa404VaKhongLuuDong() throws Exception {
        UUID userId = newUserId();
        when(lmsCourseClient.enroll(LMS_USER, SPRING))
                .thenThrow(new ResourceNotFoundException("Không tìm thấy khoá học trên LMS"));

        doPost(userId, body(SPRING, REST_API))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        assertNoRows(userId);
    }

    @Test
    void identityLoiLa503VaKhongGoiLms() throws Exception {
        UUID userId = newUserId();
        when(lmsIdentityClient.lmsUserId(userId))
                .thenThrow(new LearningException(LearningErrorCode.EXTERNAL_UNAVAILABLE));

        doPost(userId, body(SPRING, REST_API))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("EXTERNAL_UNAVAILABLE"));

        verifyNoInteractions(lmsCourseClient);
        assertNoRows(userId);
    }

    @Test
    void capKhongCoTrongAnhXaLa404KhongGoiNgoai() throws Exception {
        UUID userId = newUserId();

        doPost(userId, body("LMS-C-SQL-01", REST_API))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        verifyNoInteractions(lmsIdentityClient);
        verifyNoInteractions(lmsCourseClient);
        assertNoRows(userId);
    }

    @Test
    void thieuLmsCourseIdLa400() throws Exception {
        doPost(newUserId(), "{\"skillId\":\"" + REST_API + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void thieuSkillIdLa400() throws Exception {
        doPost(newUserId(), "{\"lmsCourseId\":\"" + SPRING + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void skillIdKhongPhaiUuidLa400BadRequest() throws Exception {
        doPost(newUserId(), "{\"lmsCourseId\":\"" + SPRING + "\",\"skillId\":\"khong-phai-uuid\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }

    @Test
    void bodyRongLa400() throws Exception {
        doPost(newUserId(), "{}").andExpect(status().isBadRequest());
    }

    @Test
    void khongCoTokenLa401() throws Exception {
        mvc.perform(post("/me/enrollments").contentType(MediaType.APPLICATION_JSON).content(body(SPRING, REST_API)))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/me/enrollments")).andExpect(status().isUnauthorized());
    }

    @Test
    void vaiTroKhacCandidateLa403VaKhongGoiNgoai() throws Exception {
        for (Role role : new Role[] {Role.HR, Role.MENTOR}) {
            String token = jwt.generateJwtToken(UUID.randomUUID(), role, UUID.randomUUID());

            mvc.perform(post("/me/enrollments")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body(SPRING, REST_API)))
                    .andExpect(status().isForbidden());
            mvc.perform(get("/me/enrollments").header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
        }

        verifyNoInteractions(lmsCourseClient);
        verifyNoInteractions(lmsIdentityClient);
    }

    // ---- GET ----

    @Test
    void danhSachMoiNhatTruocVaChiCuaNguoiGoi() throws Exception {
        UUID userId = newUserId();
        UUID otherUserId = newUserId();
        Instant now = Instant.now();
        save(userId, "LMS-C-JAVA-02", JAVA, now.minusSeconds(3600));
        save(userId, SPRING, REST_API, now);
        save(otherUserId, "LMS-C-SQL-01", SQL, now.minusSeconds(10));
        when(lmsCourseClient.courses()).thenReturn(List.of(
                new LmsCourse(SPRING, "Tên từ LMS Spring", List.of(), "BEGINNER"),
                new LmsCourse("LMS-C-JAVA-02", "Tên từ LMS Java", List.of(), "BEGINNER")));

        doList(userId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].lmsCourseId").value(SPRING))
                .andExpect(jsonPath("$[0].courseName").value("Tên từ LMS Spring"))
                .andExpect(jsonPath("$[1].lmsCourseId").value("LMS-C-JAVA-02"))
                .andExpect(jsonPath("$[1].courseName").value("Tên từ LMS Java"));
    }

    @Test
    void lmsLoiThiGetVan200VoiTenDuPhong() throws Exception {
        UUID userId = newUserId();
        save(userId, SPRING, REST_API, Instant.now());
        when(lmsCourseClient.courses()).thenThrow(new LearningException(LearningErrorCode.EXTERNAL_UNAVAILABLE));

        doList(userId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].courseName").isNotEmpty());
    }

    @Test
    void chuaGhiDanhTra200MangRongVaKhongGoiLms() throws Exception {
        UUID userId = newUserId();

        doList(userId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        verify(lmsCourseClient, never()).courses();
    }

    // ---- Hỗ trợ ----

    private static UUID skill(int n) {
        return UUID.fromString(String.format("00000000-0000-0000-0001-%012d", n));
    }

    private static String body(String courseId, UUID skillId) {
        return "{\"lmsCourseId\":\"" + courseId + "\",\"skillId\":\"" + skillId + "\"}";
    }

    private UUID newUserId() {
        UUID id = UUID.randomUUID();
        testUserIds.add(id);
        return id;
    }

    private String token(UUID userId) {
        return jwt.generateJwtToken(userId, Role.CANDIDATE, null);
    }

    private ResultActions doPost(UUID userId, String json) throws Exception {
        return mvc.perform(post("/me/enrollments")
                .header("Authorization", "Bearer " + token(userId))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private ResultActions doList(UUID userId) throws Exception {
        return mvc.perform(get("/me/enrollments").header("Authorization", "Bearer " + token(userId)));
    }

    private void save(UUID userId, String courseId, UUID skillId, Instant enrolledAt) {
        Enrollment e = new Enrollment();
        e.setUserId(userId);
        e.setLmsCourseId(courseId);
        e.setSkillId(skillId);
        e.setStatus(EnrollmentStatus.ENROLLED);
        e.setProgress(0);
        e.setEnrolledAt(enrolledAt);
        enrollmentRepository.save(e);
    }

    private void assertNoRows(UUID userId) {
        org.junit.jupiter.api.Assertions.assertTrue(
                enrollmentRepository.findByUserIdOrderByEnrolledAtDesc(userId).isEmpty());
    }
}
