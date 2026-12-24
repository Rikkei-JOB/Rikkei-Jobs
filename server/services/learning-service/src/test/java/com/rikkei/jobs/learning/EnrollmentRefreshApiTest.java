package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.learning.client.CourseEvidence;
import com.rikkei.jobs.learning.client.CourseEvidenceResult;
import com.rikkei.jobs.learning.client.LmsCourse;
import com.rikkei.jobs.learning.client.LmsCourseClient;
import com.rikkei.jobs.learning.client.LmsEnrollment;
import com.rikkei.jobs.learning.client.LmsIdentityClient;
import com.rikkei.jobs.learning.client.ProfileEvidenceClient;
import com.rikkei.jobs.learning.entity.Enrollment;
import com.rikkei.jobs.learning.entity.EnrollmentStatus;
import com.rikkei.jobs.learning.exception.LearningErrorCode;
import com.rikkei.jobs.learning.exception.LearningException;
import com.rikkei.jobs.learning.repository.EnrollmentRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Kiểm thử tích hợp {@code POST /me/enrollments/refresh}: kho thật + seed V4 trên H2, ba client ngoài là mock. */
@SpringBootTest(properties = "app.jwt.secret=test_secret_test_secret_test_secret_test_secret")
@ActiveProfiles("h2")
@AutoConfigureMockMvc
class EnrollmentRefreshApiTest {

    private static final UUID REST_API = UUID.fromString("00000000-0000-0000-0001-000000000005");
    private static final String SPRING = "LMS-C-SPRING-01";
    private static final String LMS_USER = "lms-sv-001";
    private static final String URL = "/me/enrollments/refresh";

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired EnrollmentRepository enrollmentRepository;

    @MockBean LmsCourseClient lmsCourseClient;
    @MockBean LmsIdentityClient lmsIdentityClient;
    @MockBean ProfileEvidenceClient profileEvidenceClient;

    private final List<UUID> testUserIds = new ArrayList<>();

    @BeforeEach
    void stubClients() {
        when(lmsIdentityClient.lmsUserId(any())).thenReturn(LMS_USER);
        when(lmsCourseClient.courses()).thenReturn(
                List.of(new LmsCourse(SPRING, "Spring Boot từ cơ bản", List.of(), "BEGINNER")));
    }

    @AfterEach
    void cleanUp() {
        for (UUID id : testUserIds) {
            enrollmentRepository.deleteAll(enrollmentRepository.findByUserIdOrderByEnrolledAtDesc(id));
        }
    }

    @Test
    void hoanThanhGhiBangChungDungMotLan() throws Exception {
        UUID userId = newUserId();
        Enrollment e = save(userId);
        when(lmsCourseClient.enrollments(LMS_USER)).thenReturn(List.of(remote("COMPLETED", 100, "8")));
        when(profileEvidenceClient.write(any(), any())).thenReturn(new CourseEvidenceResult("x", null));

        doRefresh(userId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].status").value("COMPLETED"))
                .andExpect(jsonPath("$[0].progress").value(100))
                .andExpect(jsonPath("$[0].score").value(80.0))
                .andExpect(jsonPath("$[0].evidenceSynced").value(true));

        ArgumentCaptor<CourseEvidence> captor = ArgumentCaptor.forClass(CourseEvidence.class);
        verify(profileEvidenceClient, times(1)).write(eq(userId), captor.capture());
        assertThat(captor.getValue().sourceRef()).isEqualTo("DT02:" + e.getId());
        assertThat(captor.getValue().score()).isEqualByComparingTo("80.00");
        assertThat(captor.getValue().skillId()).isEqualTo(REST_API);
        Enrollment db = enrollmentRepository.findById(e.getId()).orElseThrow();
        assertThat(db.getEvidenceSyncedAt()).isNotNull();
        assertThat(db.getCompletedAt()).isNotNull();

        // Lần hai: không còn dòng mở nên không gọi LMS và không ghi thêm.
        doRefresh(userId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].evidenceSynced").value(true));
        verify(profileEvidenceClient, times(1)).write(any(), any());
        verify(lmsCourseClient, times(1)).enrollments(any());
    }

    @Test
    void profileLoiGhiBuLanSau() throws Exception {
        UUID userId = newUserId();
        Enrollment e = save(userId);
        when(lmsCourseClient.enrollments(LMS_USER)).thenReturn(List.of(remote("COMPLETED", 100, "8")));
        when(profileEvidenceClient.write(any(), any()))
                .thenThrow(new LearningException(LearningErrorCode.EXTERNAL_UNAVAILABLE));

        doRefresh(userId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("COMPLETED"))
                .andExpect(jsonPath("$[0].evidenceSynced").value(false));
        assertThat(enrollmentRepository.findById(e.getId()).orElseThrow().getEvidenceSyncedAt()).isNull();

        org.mockito.Mockito.doReturn(new CourseEvidenceResult("x", null))
                .when(profileEvidenceClient).write(any(), any());
        doRefresh(userId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].evidenceSynced").value(true));

        ArgumentCaptor<CourseEvidence> captor = ArgumentCaptor.forClass(CourseEvidence.class);
        verify(profileEvidenceClient, times(2)).write(eq(userId), captor.capture());
        assertThat(captor.getAllValues()).extracting(CourseEvidence::sourceRef)
                .containsOnly("DT02:" + e.getId());
    }

    @Test
    void dangHocCapNhatTienDoKhongGhiBangChung() throws Exception {
        UUID userId = newUserId();
        save(userId);
        when(lmsCourseClient.enrollments(LMS_USER)).thenReturn(List.of(remote("IN_PROGRESS", 40, null)));

        doRefresh(userId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$[0].progress").value(40));

        verifyNoInteractions(profileEvidenceClient);
    }

    @Test
    void lmsLoiLa503VaGiuNguyenDong() throws Exception {
        UUID userId = newUserId();
        Enrollment e = save(userId);
        when(lmsCourseClient.enrollments(LMS_USER))
                .thenThrow(new LearningException(LearningErrorCode.EXTERNAL_UNAVAILABLE));

        doRefresh(userId)
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("EXTERNAL_UNAVAILABLE"));

        Enrollment db = enrollmentRepository.findById(e.getId()).orElseThrow();
        assertThat(db.getStatus()).isEqualTo(EnrollmentStatus.ENROLLED);
        assertThat(db.getProgress()).isZero();
    }

    @Test
    void chuaLienKetLmsLa404() throws Exception {
        UUID userId = newUserId();
        save(userId);
        when(lmsIdentityClient.lmsUserId(userId)).thenThrow(new ResourceNotFoundException("Chưa liên kết LMS"));

        doRefresh(userId).andExpect(status().isNotFound());
    }

    @Test
    void khongCoGhiDanhTra200MangRongVaKhongGoiNgoai() throws Exception {
        doRefresh(newUserId())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        verify(lmsCourseClient, org.mockito.Mockito.never()).enrollments(any());
        verifyNoInteractions(profileEvidenceClient);
    }

    @Test
    void cachLyKhongDoiGhiDanhCuaNguoiKhac() throws Exception {
        UUID userId = newUserId();
        UUID otherUserId = newUserId();
        save(userId);
        Enrollment other = save(otherUserId);
        when(lmsCourseClient.enrollments(LMS_USER)).thenReturn(List.of(remote("COMPLETED", 100, "8")));
        when(profileEvidenceClient.write(any(), any())).thenReturn(new CourseEvidenceResult("x", null));

        doRefresh(userId).andExpect(status().isOk());

        Enrollment db = enrollmentRepository.findById(other.getId()).orElseThrow();
        assertThat(db.getStatus()).isEqualTo(EnrollmentStatus.ENROLLED);
        assertThat(db.getEvidenceSyncedAt()).isNull();
        verify(profileEvidenceClient, times(1)).write(eq(userId), any());
        verify(profileEvidenceClient, org.mockito.Mockito.never()).write(eq(otherUserId), any());
    }

    @Test
    void khongTokenLa401() throws Exception {
        mvc.perform(post(URL)).andExpect(status().isUnauthorized());
    }

    @Test
    void vaiTroHrLa403VaKhongGoiClientNao() throws Exception {
        String token = jwt.generateJwtToken(UUID.randomUUID(), Role.HR, UUID.randomUUID());

        mvc.perform(post(URL).header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());

        verifyNoInteractions(lmsCourseClient, lmsIdentityClient, profileEvidenceClient);
    }

    // ---- Hỗ trợ ----

    private UUID newUserId() {
        UUID id = UUID.randomUUID();
        testUserIds.add(id);
        return id;
    }

    private Enrollment save(UUID userId) {
        Enrollment e = new Enrollment();
        e.setUserId(userId);
        e.setLmsCourseId(SPRING);
        e.setSkillId(REST_API);
        e.setStatus(EnrollmentStatus.ENROLLED);
        e.setProgress(0);
        e.setEnrolledAt(Instant.now());
        return enrollmentRepository.save(e);
    }

    private static LmsEnrollment remote(String status, int progress, String score) {
        return new LmsEnrollment(LMS_USER, SPRING, progress, score == null ? null : new BigDecimal(score),
                status, Instant.now());
    }

    private ResultActions doRefresh(UUID userId) throws Exception {
        String token = jwt.generateJwtToken(userId, Role.CANDIDATE, null);
        return mvc.perform(post(URL).header("Authorization", "Bearer " + token));
    }
}
