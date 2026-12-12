package com.rikkei.jobs.learning;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.learning.client.LmsCourse;
import com.rikkei.jobs.learning.client.LmsCourseClient;
import com.rikkei.jobs.learning.dto.response.GapAnalysisResponse;
import com.rikkei.jobs.learning.dto.response.GapItemResponse;
import com.rikkei.jobs.learning.dto.response.SkillRefResponse;
import com.rikkei.jobs.learning.dto.response.TargetResponse;
import com.rikkei.jobs.learning.entity.Enrollment;
import com.rikkei.jobs.learning.entity.EnrollmentStatus;
import com.rikkei.jobs.learning.entity.TargetType;
import com.rikkei.jobs.learning.exception.LearningErrorCode;
import com.rikkei.jobs.learning.exception.LearningException;
import com.rikkei.jobs.learning.repository.EnrollmentRepository;
import com.rikkei.jobs.learning.service.GapAnalysisService;
import com.rikkei.jobs.learning.util.GapPriority;
import java.math.BigDecimal;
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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Kiểm thử tích hợp {@code GET /me/course-suggestions}: kho thật và seed V4 trên H2, phân tích khoảng thiếu và LMS là mock. */
@SpringBootTest(properties = "app.jwt.secret=test_secret_test_secret_test_secret_test_secret")
@ActiveProfiles("h2")
@AutoConfigureMockMvc
class CourseSuggestionApiTest {

    private static final UUID JAVA = skill(1);
    private static final UUID REST_API = skill(5);
    private static final UUID DOCKER = skill(11);
    private static final UUID OOP = skill(13);
    private static final UUID TESTING = skill(15);

    private static final TargetResponse TARGET =
            new TargetResponse(TargetType.POSITION, UUID.fromString("00000000-0000-0000-0004-000000000001"), "Java Backend Fresher");

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired EnrollmentRepository enrollmentRepository;

    @MockBean GapAnalysisService gapService;
    @MockBean LmsCourseClient lmsClient;

    private final List<UUID> testUserIds = new ArrayList<>();
    private final java.util.Map<UUID, String> tokens = new java.util.HashMap<>();

    @BeforeEach
    void stubLms() {
        when(lmsClient.courses()).thenReturn(List.of(
                course("LMS-C-JAVA-02", "Java nâng cao"),
                course("LMS-C-SQL-01", "SQL thực hành"),
                course("LMS-C-SPRING-01", "Spring Boot từ cơ bản"),
                course("LMS-C-REACT-01", "ReactJS cơ bản"),
                course("LMS-C-GIT-01", "Git cho người mới"),
                course("LMS-C-DOCKER-01", "Docker căn bản")));
    }

    @AfterEach
    void cleanUp() {
        for (UUID id : testUserIds) {
            enrollmentRepository.deleteAll(enrollmentRepository.findByUserIdOrderByEnrolledAtDesc(id));
        }
    }

    @Test
    void goiYDungTheoBangAnhXaSeed() throws Exception {
        UUID userId = newCandidateId();
        stubGap(userId, item(OOP, "OOP", "0.00", 60), item(REST_API, "REST_API", "0.00", 60),
                item(TESTING, "TESTING", "0.00", 50), item(DOCKER, "DOCKER", "0.00", 40));

        call(userId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.target.type").value("POSITION"))
                .andExpect(jsonPath("$.target.id").value(TARGET.id().toString()))
                .andExpect(jsonPath("$.target.name").value("Java Backend Fresher"))
                .andExpect(jsonPath("$.items.length()").value(4))
                .andExpect(jsonPath("$.items[0].skill.code").value("OOP"))
                .andExpect(jsonPath("$.items[1].skill.code").value("REST_API"))
                .andExpect(jsonPath("$.items[2].skill.code").value("TESTING"))
                .andExpect(jsonPath("$.items[3].skill.code").value("DOCKER"))
                .andExpect(jsonPath("$.items[0].level").value("BASIC"))
                .andExpect(jsonPath("$.items[1].level").value("BASIC"))
                .andExpect(jsonPath("$.items[2].level").value("BASIC"))
                .andExpect(jsonPath("$.items[3].level").value("BASIC"))
                .andExpect(jsonPath("$.items[0].current").value(0))
                .andExpect(jsonPath("$.items[0].required").value(60))
                .andExpect(jsonPath("$.items[0].gap").value(60))
                .andExpect(jsonPath("$.items[2].required").value(50))
                .andExpect(jsonPath("$.items[2].gap").value(50))
                .andExpect(jsonPath("$.items[3].required").value(40))
                .andExpect(jsonPath("$.items[3].gap").value(40))
                .andExpect(jsonPath("$.items[0].courses[0].lmsCourseId").value("LMS-C-JAVA-02"))
                .andExpect(jsonPath("$.items[0].courses[0].name").value("Java nâng cao"))
                .andExpect(jsonPath("$.items[0].courses[0].lessonHint").isNotEmpty())
                .andExpect(jsonPath("$.items[0].courses[0].levelFrom").value("BASIC"))
                .andExpect(jsonPath("$.items[0].courses[0].levelTo").value("GOOD"))
                .andExpect(jsonPath("$.items[0].courses[0].enrollment").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.items[1].courses[0].lmsCourseId").value("LMS-C-SPRING-01"))
                .andExpect(jsonPath("$.items[1].courses[0].enrollment").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.items[2].courses.length()").value(0))
                .andExpect(jsonPath("$.items[3].courses[0].lmsCourseId").value("LMS-C-DOCKER-01"))
                .andExpect(jsonPath("$.items[3].courses[0].enrollment").value(org.hamcrest.Matchers.nullValue()));
    }

    @Test
    void kyNangTheoBacHienTai() throws Exception {
        UUID high = newCandidateId();
        stubGap(high, item(JAVA, "JAVA", "85.00", 90));
        call(high)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].skill.code").value("JAVA"))
                .andExpect(jsonPath("$.items[0].level").value("EXCELLENT"))
                .andExpect(jsonPath("$.items[0].courses.length()").value(0));

        UUID good = newCandidateId();
        stubGap(good, item(JAVA, "JAVA", "72.00", 90));
        call(good)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].level").value("GOOD"))
                .andExpect(jsonPath("$.items[0].courses.length()").value(1))
                .andExpect(jsonPath("$.items[0].courses[0].lmsCourseId").value("LMS-C-JAVA-02"));
    }

    @Test
    void daGhiDanhThiHienTrangThaiChiCuaNguoiGoi() throws Exception {
        UUID userId = newCandidateId();
        UUID other = newCandidateId();
        saveEnrollment(userId, "LMS-C-SPRING-01", REST_API, EnrollmentStatus.IN_PROGRESS, 40);
        saveEnrollment(other, "LMS-C-DOCKER-01", DOCKER, EnrollmentStatus.COMPLETED, 100);
        stubGap(userId, item(OOP, "OOP", "0.00", 60), item(REST_API, "REST_API", "0.00", 60),
                item(DOCKER, "DOCKER", "0.00", 40));

        call(userId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[1].courses[0].lmsCourseId").value("LMS-C-SPRING-01"))
                .andExpect(jsonPath("$.items[1].courses[0].enrollment.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.items[1].courses[0].enrollment.progress").value(40))
                .andExpect(jsonPath("$.items[1].courses[0].enrollment.skillId").value(REST_API.toString()))
                .andExpect(jsonPath("$.items[0].courses[0].enrollment").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.items[2].courses[0].enrollment").value(org.hamcrest.Matchers.nullValue()));
    }

    @Test
    void chuyenTiepToken() throws Exception {
        UUID userId = newCandidateId();
        stubGap(userId, item(OOP, "OOP", "0.00", 60));
        String token = candidateToken(userId);

        mvc.perform(get("/me/course-suggestions").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        verify(gapService).analyze(userId, "Bearer " + token, null);
    }

    @Test
    void khongCoTokenLa401() throws Exception {
        mvc.perform(get("/me/course-suggestions"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void tokenHrLa403VaKhongGoiGapService() throws Exception {
        String token = jwt.generateJwtToken(UUID.randomUUID(), Role.HR, UUID.randomUUID());

        mvc.perform(get("/me/course-suggestions").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        verifyNoInteractions(gapService);
    }

    @Test
    void chuaChonMucTieuLa404TargetNotSet() throws Exception {
        UUID userId = newCandidateId();
        when(gapService.analyze(any(), any(), any())).thenThrow(new LearningException(LearningErrorCode.TARGET_NOT_SET));

        call(userId)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TARGET_NOT_SET"));
    }

    @Test
    void lmsLoiLa503ExternalUnavailable() throws Exception {
        UUID userId = newCandidateId();
        stubGap(userId, item(OOP, "OOP", "0.00", 60));
        when(lmsClient.courses()).thenThrow(new LearningException(LearningErrorCode.EXTERNAL_UNAVAILABLE));

        call(userId)
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("EXTERNAL_UNAVAILABLE"));
    }

    @Test
    void khongCoKyNangThieuTra200ItemsRongVaKhongGoiLms() throws Exception {
        UUID userId = newCandidateId();
        stubGap(userId);

        call(userId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.items.length()").value(0));

        verify(lmsClient, never()).courses();
    }

    // ---- Hỗ trợ ----

    private static UUID skill(int n) {
        return UUID.fromString(String.format("00000000-0000-0000-0001-%012d", n));
    }

    private static LmsCourse course(String id, String name) {
        return new LmsCourse(id, name, List.of(), "BEGINNER");
    }

    private static GapItemResponse item(UUID skillId, String code, String current, int required) {
        BigDecimal cur = new BigDecimal(current);
        return new GapItemResponse(
                new SkillRefResponse(skillId, code, "Tên " + code),
                true,
                required,
                cur,
                BigDecimal.valueOf(required).subtract(cur).setScale(2),
                GapPriority.HIGH);
    }

    private void stubGap(UUID userId, GapItemResponse... items) {
        when(gapService.analyze(userId, "Bearer " + candidateToken(userId), null))
                .thenReturn(new GapAnalysisResponse(TARGET, 0, List.of(items)));
    }

    private void saveEnrollment(UUID userId, String courseId, UUID skillId, EnrollmentStatus status, int progress) {
        Enrollment e = new Enrollment();
        e.setUserId(userId);
        e.setLmsCourseId(courseId);
        e.setSkillId(skillId);
        e.setStatus(status);
        e.setProgress(progress);
        e.setEnrolledAt(Instant.now());
        enrollmentRepository.save(e);
    }

    private ResultActions call(UUID userId) throws Exception {
        return mvc.perform(get("/me/course-suggestions").header("Authorization", "Bearer " + candidateToken(userId)));
    }

    private UUID newCandidateId() {
        UUID id = UUID.randomUUID();
        testUserIds.add(id);
        return id;
    }

    /** Token được nhớ theo người dùng để chuỗi header khớp tuyệt đối giữa lúc giả lập và lúc gọi. */
    private String candidateToken(UUID userId) {
        return tokens.computeIfAbsent(userId, id -> jwt.generateJwtToken(id, Role.CANDIDATE, null));
    }
}
