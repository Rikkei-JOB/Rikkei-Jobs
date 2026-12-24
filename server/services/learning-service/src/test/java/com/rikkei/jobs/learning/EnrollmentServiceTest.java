package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.learning.client.LmsCourse;
import com.rikkei.jobs.learning.client.LmsCourseClient;
import com.rikkei.jobs.learning.client.LmsEnrollment;
import com.rikkei.jobs.learning.client.LmsIdentityClient;
import com.rikkei.jobs.learning.dto.request.EnrollRequest;
import com.rikkei.jobs.learning.dto.response.EnrollmentResponse;
import com.rikkei.jobs.learning.entity.Enrollment;
import com.rikkei.jobs.learning.entity.EnrollmentStatus;
import com.rikkei.jobs.learning.entity.SkillCourseMapping;
import com.rikkei.jobs.learning.exception.LearningErrorCode;
import com.rikkei.jobs.learning.exception.LearningException;
import com.rikkei.jobs.learning.mapper.EnrollmentMapper;
import com.rikkei.jobs.learning.repository.EnrollmentRepository;
import com.rikkei.jobs.learning.repository.SkillCourseMappingRepository;
import com.rikkei.jobs.learning.service.CohortSyncService;
import com.rikkei.jobs.learning.service.LearningPathReconciler;
import com.rikkei.jobs.learning.service.impl.EnrollmentServiceImpl;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

/** Kiểm thử thuần Mockito cho {@link EnrollmentServiceImpl}: thứ tự gọi, không lưu khi lỗi ngoài, unique thành 409. */
@ExtendWith(MockitoExtension.class)
class EnrollmentServiceTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID REST_API = UUID.fromString("00000000-0000-0000-0001-000000000005");
    private static final UUID OTHER_SKILL = UUID.randomUUID();
    private static final String COURSE = "LMS-C-SPRING-01";
    private static final String COURSE_NAME = "Spring Boot từ cơ bản";
    private static final String LMS_USER = "lms-sv-001";

    @Mock
    private SkillCourseMappingRepository mappingRepository;
    @Mock
    private EnrollmentRepository enrollmentRepository;
    @Mock
    private LmsIdentityClient lmsIdentityClient;
    @Mock
    private LmsCourseClient lmsCourseClient;
    @Mock
    private LearningPathReconciler learningPathReconciler;
    @Mock
    private CohortSyncService cohortSyncService;

    private EnrollmentServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new EnrollmentServiceImpl(
                mappingRepository, enrollmentRepository, lmsIdentityClient, lmsCourseClient, new EnrollmentMapper(),
                learningPathReconciler, cohortSyncService);
    }

    private static SkillCourseMapping mapping(String courseId, UUID skillId, String name) {
        SkillCourseMapping m = new SkillCourseMapping();
        m.setId(UUID.randomUUID());
        m.setSkillId(skillId);
        m.setLmsCourseId(courseId);
        m.setCourseName(name);
        return m;
    }

    private static LmsEnrollment lmsEnrollment(Instant enrolledAt) {
        return new LmsEnrollment(LMS_USER, COURSE, 0, null, "ENROLLED", enrolledAt);
    }

    private static Enrollment enrollment(String courseId, UUID skillId, Instant enrolledAt) {
        Enrollment e = new Enrollment();
        e.setId(UUID.randomUUID());
        e.setUserId(USER_ID);
        e.setLmsCourseId(courseId);
        e.setSkillId(skillId);
        e.setStatus(EnrollmentStatus.ENROLLED);
        e.setProgress(0);
        e.setEnrolledAt(enrolledAt);
        return e;
    }

    private static EnrollRequest request() {
        return new EnrollRequest(COURSE, REST_API);
    }

    private void stubMappingFound() {
        when(mappingRepository.findByLmsCourseIdAndSkillId(COURSE, REST_API))
                .thenReturn(Optional.of(mapping(COURSE, REST_API, COURSE_NAME)));
    }

    private void stubSaveEcho() {
        when(enrollmentRepository.save(any(Enrollment.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    // ---------------------------------------------------------------- enroll

    @Test
    void enroll_thanhCong_goiDungThuTuVaLuuDungDuLieu() {
        Instant lmsTime = Instant.parse("2026-12-01T03:00:00Z");
        stubMappingFound();
        when(enrollmentRepository.existsByUserIdAndLmsCourseId(USER_ID, COURSE)).thenReturn(false);
        when(lmsIdentityClient.lmsUserId(USER_ID)).thenReturn(LMS_USER);
        when(lmsCourseClient.enroll(LMS_USER, COURSE)).thenReturn(lmsEnrollment(lmsTime));
        stubSaveEcho();

        EnrollmentResponse response = service.enroll(USER_ID, request());

        InOrder order = inOrder(mappingRepository, enrollmentRepository, lmsIdentityClient, lmsCourseClient);
        order.verify(mappingRepository).findByLmsCourseIdAndSkillId(COURSE, REST_API);
        order.verify(enrollmentRepository).existsByUserIdAndLmsCourseId(USER_ID, COURSE);
        order.verify(lmsIdentityClient).lmsUserId(USER_ID);
        order.verify(lmsCourseClient).enroll(LMS_USER, COURSE);
        order.verify(enrollmentRepository).save(any(Enrollment.class));

        ArgumentCaptor<Enrollment> captor = ArgumentCaptor.forClass(Enrollment.class);
        verify(enrollmentRepository).save(captor.capture());
        Enrollment saved = captor.getValue();
        assertThat(saved.getUserId()).isEqualTo(USER_ID);
        assertThat(saved.getLmsCourseId()).isEqualTo(COURSE);
        assertThat(saved.getSkillId()).isEqualTo(REST_API);
        assertThat(saved.getStatus()).isEqualTo(EnrollmentStatus.ENROLLED);
        assertThat(saved.getProgress()).isZero();
        assertThat(saved.getScore()).isNull();
        assertThat(saved.getEvidenceSyncedAt()).isNull();
        assertThat(saved.getEnrolledAt()).isEqualTo(lmsTime);

        assertThat(response.courseName()).isEqualTo(COURSE_NAME);
        assertThat(response.evidenceSynced()).isFalse();
    }

    @Test
    void enroll_lmsKhongTraEnrolledAt_banLuuVanCoEnrolledAt() {
        stubMappingFound();
        when(enrollmentRepository.existsByUserIdAndLmsCourseId(USER_ID, COURSE)).thenReturn(false);
        when(lmsIdentityClient.lmsUserId(USER_ID)).thenReturn(LMS_USER);
        when(lmsCourseClient.enroll(LMS_USER, COURSE)).thenReturn(lmsEnrollment(null));
        stubSaveEcho();

        service.enroll(USER_ID, request());

        ArgumentCaptor<Enrollment> captor = ArgumentCaptor.forClass(Enrollment.class);
        verify(enrollmentRepository).save(captor.capture());
        assertThat(captor.getValue().getEnrolledAt()).isNotNull();
    }

    @Test
    void enroll_khongCoMapping_nemNotFoundVaKhongGoiNgoai() {
        when(mappingRepository.findByLmsCourseIdAndSkillId(COURSE, REST_API)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.enroll(USER_ID, request())).isInstanceOf(ResourceNotFoundException.class);

        verifyNoInteractions(lmsIdentityClient, lmsCourseClient);
        verify(enrollmentRepository, never()).save(any());
    }

    @Test
    void enroll_daGhiDanh_nemAlreadyEnrolledVaKhongGoiNgoai() {
        stubMappingFound();
        when(enrollmentRepository.existsByUserIdAndLmsCourseId(USER_ID, COURSE)).thenReturn(true);

        assertThatThrownBy(() -> service.enroll(USER_ID, request()))
                .isInstanceOfSatisfying(LearningException.class,
                        e -> assertThat(e.getCode()).isEqualTo(LearningErrorCode.ALREADY_ENROLLED));

        verifyNoInteractions(lmsIdentityClient, lmsCourseClient);
        verify(enrollmentRepository, never()).save(any());
    }

    @Test
    void enroll_cungKhoaKhacKyNang_vanAlreadyEnrolled() {
        // Kỹ năng thứ hai cũng có mapping tới cùng khoá; ràng buộc theo (user, khoá) nên vẫn là trùng.
        when(mappingRepository.findByLmsCourseIdAndSkillId(COURSE, OTHER_SKILL))
                .thenReturn(Optional.of(mapping(COURSE, OTHER_SKILL, COURSE_NAME)));
        when(enrollmentRepository.existsByUserIdAndLmsCourseId(USER_ID, COURSE)).thenReturn(true);

        assertThatThrownBy(() -> service.enroll(USER_ID, new EnrollRequest(COURSE, OTHER_SKILL)))
                .isInstanceOfSatisfying(LearningException.class,
                        e -> assertThat(e.getCode()).isEqualTo(LearningErrorCode.ALREADY_ENROLLED));

        verifyNoInteractions(lmsIdentityClient, lmsCourseClient);
        verify(enrollmentRepository, never()).save(any());
    }

    @Test
    void enroll_identityKhongTimThay_lanNguyenVaKhongGoiLms() {
        stubMappingFound();
        when(enrollmentRepository.existsByUserIdAndLmsCourseId(USER_ID, COURSE)).thenReturn(false);
        ResourceNotFoundException ex = new ResourceNotFoundException("Không có tài khoản LMS");
        when(lmsIdentityClient.lmsUserId(USER_ID)).thenThrow(ex);

        assertThatThrownBy(() -> service.enroll(USER_ID, request())).isSameAs(ex);

        verifyNoInteractions(lmsCourseClient);
        verify(enrollmentRepository, never()).save(any());
    }

    @Test
    void enroll_identityKhongKhaDung_lanNguyenVaKhongGoiLms() {
        stubMappingFound();
        when(enrollmentRepository.existsByUserIdAndLmsCourseId(USER_ID, COURSE)).thenReturn(false);
        LearningException ex = new LearningException(LearningErrorCode.EXTERNAL_UNAVAILABLE);
        when(lmsIdentityClient.lmsUserId(USER_ID)).thenThrow(ex);

        assertThatThrownBy(() -> service.enroll(USER_ID, request())).isSameAs(ex);

        verifyNoInteractions(lmsCourseClient);
        verify(enrollmentRepository, never()).save(any());
    }

    private void assertLmsEnrollFailurePropagates(RuntimeException ex) {
        stubMappingFound();
        when(enrollmentRepository.existsByUserIdAndLmsCourseId(USER_ID, COURSE)).thenReturn(false);
        when(lmsIdentityClient.lmsUserId(USER_ID)).thenReturn(LMS_USER);
        when(lmsCourseClient.enroll(LMS_USER, COURSE)).thenThrow(ex);

        assertThatThrownBy(() -> service.enroll(USER_ID, request())).isSameAs(ex);

        verify(enrollmentRepository, never()).save(any());
    }

    // ---- LMS trả 409 (đã ghi danh) nhưng bảng local lệch: tự hồi phục thay vì kẹt 409 ----

    private void stub409OnEnroll() {
        stubMappingFound();
        when(enrollmentRepository.existsByUserIdAndLmsCourseId(USER_ID, COURSE)).thenReturn(false);
        when(lmsIdentityClient.lmsUserId(USER_ID)).thenReturn(LMS_USER);
        when(lmsCourseClient.enroll(LMS_USER, COURSE))
                .thenThrow(new LearningException(LearningErrorCode.ALREADY_ENROLLED));
    }

    @Test
    void enroll_lms409_localChuaCo_hoiPhucTuDanhSachLms() {
        Instant lmsTime = Instant.parse("2026-12-01T03:00:00Z");
        stub409OnEnroll();
        when(enrollmentRepository.findByUserIdAndLmsCourseId(USER_ID, COURSE)).thenReturn(Optional.empty());
        when(lmsCourseClient.enrollments(LMS_USER)).thenReturn(List.of(
                new LmsEnrollment(LMS_USER, "C-OTHER", 10, null, "IN_PROGRESS", lmsTime),
                new LmsEnrollment(LMS_USER, COURSE, 100, new BigDecimal("8"), "COMPLETED", lmsTime)));
        stubSaveEcho();

        EnrollmentResponse response = service.enroll(USER_ID, request());

        ArgumentCaptor<Enrollment> captor = ArgumentCaptor.forClass(Enrollment.class);
        verify(enrollmentRepository).save(captor.capture());
        Enrollment saved = captor.getValue();
        assertThat(saved.getUserId()).isEqualTo(USER_ID);
        assertThat(saved.getLmsCourseId()).isEqualTo(COURSE);
        assertThat(saved.getSkillId()).isEqualTo(REST_API);
        assertThat(saved.getStatus()).isEqualTo(EnrollmentStatus.COMPLETED);
        assertThat(saved.getProgress()).isEqualTo(100);
        assertThat(saved.getScore()).isEqualByComparingTo("80.00");
        assertThat(saved.getEnrolledAt()).isEqualTo(lmsTime);
        assertThat(saved.getCompletedAt()).isNotNull();
        assertThat(response.lmsCourseId()).isEqualTo(COURSE);
        assertThat(response.courseName()).isEqualTo(COURSE_NAME);
    }

    @Test
    void enroll_lms409_localDaCo_traDongLocalKhongGoiDanhSach() {
        stub409OnEnroll();
        Enrollment existing = enrollment(COURSE, REST_API, Instant.parse("2026-12-01T00:00:00Z"));
        when(enrollmentRepository.findByUserIdAndLmsCourseId(USER_ID, COURSE)).thenReturn(Optional.of(existing));

        EnrollmentResponse response = service.enroll(USER_ID, request());

        assertThat(response.lmsCourseId()).isEqualTo(COURSE);
        verify(enrollmentRepository, never()).save(any());
        verify(lmsCourseClient, never()).enrollments(any());
    }

    @Test
    void enroll_lms409_lmsKhongLietKeKhoa_giuNguyen409() {
        stub409OnEnroll();
        when(enrollmentRepository.findByUserIdAndLmsCourseId(USER_ID, COURSE)).thenReturn(Optional.empty());
        when(lmsCourseClient.enrollments(LMS_USER)).thenReturn(List.of());

        assertThatThrownBy(() -> service.enroll(USER_ID, request()))
                .isInstanceOfSatisfying(LearningException.class,
                        e -> assertThat(e.getCode()).isEqualTo(LearningErrorCode.ALREADY_ENROLLED));

        verify(enrollmentRepository, never()).save(any());
    }

    @Test
    void enroll_lmsKhongKhaDung_lanNguyenVaKhongLuu() {
        assertLmsEnrollFailurePropagates(new LearningException(LearningErrorCode.EXTERNAL_UNAVAILABLE));
    }

    @Test
    void enroll_lmsKhongTimThay_lanNguyenVaKhongLuu() {
        assertLmsEnrollFailurePropagates(new ResourceNotFoundException("LMS không có khoá học"));
    }

    @Test
    void enroll_saveViPhamUnique_dongChuaCo_thanhAlreadyEnrolled() {
        stubMappingFound();
        when(enrollmentRepository.existsByUserIdAndLmsCourseId(USER_ID, COURSE)).thenReturn(false);
        when(lmsIdentityClient.lmsUserId(USER_ID)).thenReturn(LMS_USER);
        when(lmsCourseClient.enroll(LMS_USER, COURSE)).thenReturn(lmsEnrollment(Instant.now()));
        when(enrollmentRepository.save(any(Enrollment.class))).thenThrow(new DataIntegrityViolationException("uq"));
        when(enrollmentRepository.findByUserIdAndLmsCourseId(USER_ID, COURSE)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.enroll(USER_ID, request()))
                .isInstanceOfSatisfying(LearningException.class,
                        e -> assertThat(e.getCode()).isEqualTo(LearningErrorCode.ALREADY_ENROLLED));
    }

    @Test
    void enroll_saveViPhamUnique_dongDaCo_traDongDoKhong409() {
        stubMappingFound();
        when(enrollmentRepository.existsByUserIdAndLmsCourseId(USER_ID, COURSE)).thenReturn(false);
        when(lmsIdentityClient.lmsUserId(USER_ID)).thenReturn(LMS_USER);
        when(lmsCourseClient.enroll(LMS_USER, COURSE)).thenReturn(lmsEnrollment(Instant.now()));
        when(enrollmentRepository.save(any(Enrollment.class))).thenThrow(new DataIntegrityViolationException("uq"));
        Enrollment existing = enrollment(COURSE, REST_API, Instant.parse("2026-12-01T00:00:00Z"));
        when(enrollmentRepository.findByUserIdAndLmsCourseId(USER_ID, COURSE)).thenReturn(Optional.of(existing));

        // Request kia vừa tạo dòng; nhất quán với reconcile, trả dòng đã có thay vì 409.
        EnrollmentResponse response = service.enroll(USER_ID, request());

        assertThat(response.lmsCourseId()).isEqualTo(COURSE);
        assertThat(response.courseName()).isEqualTo(COURSE_NAME);
    }

    // ---- móc lộ trình học (DT-03) ----

    @Test
    void reconcileCalledAfterEnroll() {
        stubMappingFound();
        when(enrollmentRepository.existsByUserIdAndLmsCourseId(USER_ID, COURSE)).thenReturn(false);
        when(lmsIdentityClient.lmsUserId(USER_ID)).thenReturn(LMS_USER);
        when(lmsCourseClient.enroll(LMS_USER, COURSE)).thenReturn(lmsEnrollment(Instant.now()));
        stubSaveEcho();

        service.enroll(USER_ID, request());

        InOrder order = inOrder(enrollmentRepository, learningPathReconciler);
        order.verify(enrollmentRepository).save(any(Enrollment.class));
        order.verify(learningPathReconciler).reconcile(USER_ID);
    }

    @Test
    void reconcileCalledAfterRecoveryFromLms409() {
        stub409OnEnroll();
        when(enrollmentRepository.findByUserIdAndLmsCourseId(USER_ID, COURSE)).thenReturn(Optional.empty());
        when(lmsCourseClient.enrollments(LMS_USER)).thenReturn(List.of(
                new LmsEnrollment(LMS_USER, COURSE, 100, new BigDecimal("8"), "COMPLETED", Instant.now())));
        stubSaveEcho();

        service.enroll(USER_ID, request());

        verify(learningPathReconciler).reconcile(USER_ID);
    }

    @Test
    void reconcileNotCalledWhenEnrollFails() {
        stubMappingFound();
        when(enrollmentRepository.existsByUserIdAndLmsCourseId(USER_ID, COURSE)).thenReturn(false);
        when(lmsIdentityClient.lmsUserId(USER_ID)).thenReturn(LMS_USER);
        when(lmsCourseClient.enroll(LMS_USER, COURSE))
                .thenThrow(new LearningException(LearningErrorCode.EXTERNAL_UNAVAILABLE));

        assertThatThrownBy(() -> service.enroll(USER_ID, request())).isInstanceOf(LearningException.class);

        verifyNoInteractions(learningPathReconciler);
    }

    @Test
    void reconcileFailureDoesNotBreakEnroll() {
        stubMappingFound();
        when(enrollmentRepository.existsByUserIdAndLmsCourseId(USER_ID, COURSE)).thenReturn(false);
        when(lmsIdentityClient.lmsUserId(USER_ID)).thenReturn(LMS_USER);
        when(lmsCourseClient.enroll(LMS_USER, COURSE)).thenReturn(lmsEnrollment(Instant.now()));
        stubSaveEcho();
        doThrow(new IllegalStateException("reconcile lỗi")).when(learningPathReconciler).reconcile(USER_ID);

        EnrollmentResponse response = service.enroll(USER_ID, request());

        assertThat(response.lmsCourseId()).isEqualTo(COURSE);
        verify(learningPathReconciler).reconcile(USER_ID);
    }

    // ---- đồng bộ cohort (DT-04) ----

    @Test
    void enrollCallsCohortSyncAfterSuccess() {
        stubMappingFound();
        when(enrollmentRepository.existsByUserIdAndLmsCourseId(USER_ID, COURSE)).thenReturn(false);
        when(lmsIdentityClient.lmsUserId(USER_ID)).thenReturn(LMS_USER);
        when(lmsCourseClient.enroll(LMS_USER, COURSE)).thenReturn(lmsEnrollment(Instant.now()));
        stubSaveEcho();

        service.enroll(USER_ID, request());

        InOrder order = inOrder(enrollmentRepository, cohortSyncService);
        order.verify(enrollmentRepository).save(any(Enrollment.class));
        order.verify(cohortSyncService).sync(USER_ID);
    }

    @Test
    void enrollStillSucceedsWhenCohortSyncThrows() {
        stubMappingFound();
        when(enrollmentRepository.existsByUserIdAndLmsCourseId(USER_ID, COURSE)).thenReturn(false);
        when(lmsIdentityClient.lmsUserId(USER_ID)).thenReturn(LMS_USER);
        when(lmsCourseClient.enroll(LMS_USER, COURSE)).thenReturn(lmsEnrollment(Instant.now()));
        stubSaveEcho();
        doThrow(new IllegalStateException("sync lỗi")).when(cohortSyncService).sync(USER_ID);

        EnrollmentResponse response = service.enroll(USER_ID, request());

        assertThat(response.lmsCourseId()).isEqualTo(COURSE);
        verify(cohortSyncService).sync(USER_ID);
    }

    // ------------------------------------------------------------------ list

    @Test
    void list_khongCoGhiDanh_traRongVaKhongGoiLms() {
        when(enrollmentRepository.findByUserIdOrderByEnrolledAtDesc(USER_ID)).thenReturn(List.of());

        assertThat(service.list(USER_ID)).isEmpty();

        verifyNoInteractions(lmsCourseClient);
    }

    @Test
    void list_layTenTuLmsVaGiuThuTuRepository() {
        Enrollment newer = enrollment("C-NEW", REST_API, Instant.parse("2026-12-02T00:00:00Z"));
        Enrollment older = enrollment("C-OLD", OTHER_SKILL, Instant.parse("2026-12-01T00:00:00Z"));
        when(enrollmentRepository.findByUserIdOrderByEnrolledAtDesc(USER_ID)).thenReturn(List.of(newer, older));
        when(lmsCourseClient.courses()).thenReturn(List.of(
                new LmsCourse("C-OLD", "Tên cũ từ LMS", List.of(), "BASIC"),
                new LmsCourse("C-NEW", "Tên mới từ LMS", List.of(), "BASIC")));

        List<EnrollmentResponse> result = service.list(USER_ID);

        assertThat(result).extracting(EnrollmentResponse::lmsCourseId).containsExactly("C-NEW", "C-OLD");
        assertThat(result).extracting(EnrollmentResponse::courseName)
                .containsExactly("Tên mới từ LMS", "Tên cũ từ LMS");
    }

    @Test
    void list_lmsLoi_dungTenMappingHoacMaKhoa() {
        Enrollment withMapping = enrollment(COURSE, REST_API, Instant.parse("2026-12-02T00:00:00Z"));
        Enrollment noMapping = enrollment("C-NOMAP", OTHER_SKILL, Instant.parse("2026-12-01T00:00:00Z"));
        when(enrollmentRepository.findByUserIdOrderByEnrolledAtDesc(USER_ID))
                .thenReturn(List.of(withMapping, noMapping));
        when(lmsCourseClient.courses()).thenThrow(new LearningException(LearningErrorCode.EXTERNAL_UNAVAILABLE));
        when(mappingRepository.findByLmsCourseIdAndSkillId(COURSE, REST_API))
                .thenReturn(Optional.of(mapping(COURSE, REST_API, COURSE_NAME)));
        when(mappingRepository.findByLmsCourseIdAndSkillId(eq("C-NOMAP"), eq(OTHER_SKILL)))
                .thenReturn(Optional.empty());

        List<EnrollmentResponse> result = service.list(USER_ID);

        assertThat(result).extracting(EnrollmentResponse::courseName).containsExactly(COURSE_NAME, "C-NOMAP");
    }

    @Test
    void list_scoreVaEvidenceSyncedDuocMapDung() {
        Enrollment done = enrollment(COURSE, REST_API, Instant.now());
        done.setScore(new BigDecimal("85.50"));
        done.setEvidenceSyncedAt(Instant.now());
        when(enrollmentRepository.findByUserIdOrderByEnrolledAtDesc(USER_ID)).thenReturn(List.of(done));
        when(lmsCourseClient.courses()).thenReturn(List.of(new LmsCourse(COURSE, COURSE_NAME, List.of(), "BASIC")));

        EnrollmentResponse r = service.list(USER_ID).get(0);

        assertThat(r.evidenceSynced()).isTrue();
        assertThat(r.score()).isEqualByComparingTo("85.50");
    }
}
