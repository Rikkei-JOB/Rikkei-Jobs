package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.rikkei.jobs.learning.client.CourseEvidence;
import com.rikkei.jobs.learning.client.CourseEvidenceResult;
import com.rikkei.jobs.learning.client.LmsCourseClient;
import com.rikkei.jobs.learning.client.LmsEnrollment;
import com.rikkei.jobs.learning.client.LmsIdentityClient;
import com.rikkei.jobs.learning.client.ProfileEvidenceClient;
import com.rikkei.jobs.learning.dto.response.EnrollmentResponse;
import com.rikkei.jobs.learning.entity.Enrollment;
import com.rikkei.jobs.learning.entity.EnrollmentStatus;
import com.rikkei.jobs.learning.entity.SkillCourseMapping;
import com.rikkei.jobs.learning.exception.LearningErrorCode;
import com.rikkei.jobs.learning.exception.LearningException;
import com.rikkei.jobs.learning.repository.EnrollmentRepository;
import com.rikkei.jobs.learning.repository.SkillCourseMappingRepository;
import com.rikkei.jobs.learning.service.EnrollmentService;
import com.rikkei.jobs.learning.service.LearningPathReconciler;
import com.rikkei.jobs.learning.service.impl.EnrollmentRefreshServiceImpl;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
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
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

/** Kiểm thử thuần Mockito cho {@link EnrollmentRefreshServiceImpl}: quy tắc đồng bộ, thời điểm ghi bằng chứng, lỗi ngoài. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class EnrollmentRefreshServiceTest {

    private static final UUID REST_API = UUID.fromString("00000000-0000-0000-0001-000000000005");
    private static final String SPRING = "LMS-C-SPRING-01";
    private static final String JAVA = "LMS-C-JAVA-02";
    private static final String LMS_USER = "lms-sv-001";

    @Mock EnrollmentRepository enrollmentRepository;
    @Mock SkillCourseMappingRepository mappingRepository;
    @Mock LmsIdentityClient identityClient;
    @Mock LmsCourseClient lmsCourseClient;
    @Mock ProfileEvidenceClient profileEvidenceClient;
    @Mock EnrollmentService enrollmentService;
    @Mock LearningPathReconciler learningPathReconciler;

    private EnrollmentRefreshServiceImpl service;
    private final UUID userId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new EnrollmentRefreshServiceImpl(enrollmentRepository, mappingRepository, identityClient,
                lmsCourseClient, profileEvidenceClient, enrollmentService, learningPathReconciler);
        when(identityClient.lmsUserId(userId)).thenReturn(LMS_USER);
        when(enrollmentRepository.save(any(Enrollment.class))).thenAnswer(inv -> inv.getArgument(0));
        SkillCourseMapping mapping = new SkillCourseMapping();
        mapping.setCourseName("Spring Boot từ cơ bản");
        when(mappingRepository.findByLmsCourseIdAndSkillId(SPRING, REST_API)).thenReturn(Optional.of(mapping));
        when(profileEvidenceClient.write(any(), any())).thenReturn(new CourseEvidenceResult("x", null));
    }

    // ---- sync ----

    @Test
    void khongCoDongMoKhongGoiNgoai() {
        when(enrollmentRepository.findOpenByUserId(userId)).thenReturn(List.of());

        service.sync(userId);

        verifyNoInteractions(identityClient, lmsCourseClient, profileEvidenceClient);
        verify(enrollmentRepository, never()).save(any());
    }

    @Test
    void dangHocCapNhatTrangThaiVaTienDoKhongGhiBangChung() {
        Enrollment e = enrollment(SPRING, EnrollmentStatus.ENROLLED, 0, null);
        open(e);
        remote(remote(SPRING, "IN_PROGRESS", 40, null));

        service.sync(userId);

        assertThat(e.getStatus()).isEqualTo(EnrollmentStatus.IN_PROGRESS);
        assertThat(e.getProgress()).isEqualTo(40);
        assertThat(e.getCompletedAt()).isNull();
        verify(enrollmentRepository).save(e);
        verifyNoInteractions(profileEvidenceClient);
    }

    @Test
    void hoanThanhLuuTruocRoiMoiGhiBangChungRoiLuuLanHai() {
        Enrollment e = enrollment(SPRING, EnrollmentStatus.ENROLLED, 0, null);
        open(e);
        remote(remote(SPRING, "COMPLETED", 100, new BigDecimal("8")));
        List<Boolean> savedSynced = new ArrayList<>();
        List<BigDecimal> savedScores = new ArrayList<>();
        List<EnrollmentStatus> savedStatuses = new ArrayList<>();
        List<Boolean> savedCompleted = new ArrayList<>();
        when(enrollmentRepository.save(any(Enrollment.class))).thenAnswer(inv -> {
            Enrollment saved = inv.getArgument(0);
            savedSynced.add(saved.getEvidenceSyncedAt() != null);
            savedScores.add(saved.getScore());
            savedStatuses.add(saved.getStatus());
            savedCompleted.add(saved.getCompletedAt() != null);
            return saved;
        });

        service.sync(userId);

        InOrder order = inOrder(enrollmentRepository, profileEvidenceClient);
        order.verify(enrollmentRepository).save(e);
        ArgumentCaptor<CourseEvidence> captor = ArgumentCaptor.forClass(CourseEvidence.class);
        order.verify(profileEvidenceClient).write(org.mockito.ArgumentMatchers.eq(userId), captor.capture());
        order.verify(enrollmentRepository).save(e);

        // Lần save đầu: đã COMPLETED, điểm 80.00, có completedAt, chưa đánh dấu đồng bộ.
        assertThat(savedStatuses.get(0)).isEqualTo(EnrollmentStatus.COMPLETED);
        assertThat(savedScores.get(0)).isEqualByComparingTo("80.00");
        assertThat(savedCompleted.get(0)).isTrue();
        assertThat(savedSynced.get(0)).isFalse();
        // Lần save thứ hai: đã có evidenceSyncedAt.
        assertThat(savedSynced).hasSize(2);
        assertThat(savedSynced.get(1)).isTrue();

        CourseEvidence evidence = captor.getValue();
        assertThat(evidence.sourceRef()).isEqualTo("DT02:" + e.getId());
        assertThat(evidence.skillId()).isEqualTo(REST_API);
        assertThat(evidence.score()).isEqualByComparingTo("80.00");
        assertThat(evidence.title()).isEqualTo("Khoá LMS: Spring Boot từ cơ bản");
        assertThat(evidence.recordedAt()).isEqualTo(e.getCompletedAt());
        assertThat(e.getEvidenceSyncedAt()).isNotNull();
    }

    @Test
    void ghiBangChungLoiKhongNemVaGiuTrangThaiHoanThanh() {
        Enrollment e = enrollment(SPRING, EnrollmentStatus.ENROLLED, 0, null);
        open(e);
        remote(remote(SPRING, "COMPLETED", 100, new BigDecimal("8")));
        when(profileEvidenceClient.write(any(), any()))
                .thenThrow(new LearningException(LearningErrorCode.EXTERNAL_UNAVAILABLE));

        service.sync(userId);

        assertThat(e.getStatus()).isEqualTo(EnrollmentStatus.COMPLETED);
        assertThat(e.getEvidenceSyncedAt()).isNull();
        verify(enrollmentRepository).save(e);
    }

    @Test
    void dongDaCoCompletedAtGiuNguyenVaGhiBangChungLanSau() {
        Instant old = Instant.parse("2026-01-01T00:00:00Z");
        Enrollment e = enrollment(SPRING, EnrollmentStatus.COMPLETED, 100, new BigDecimal("80.00"));
        e.setCompletedAt(old);
        open(e);
        remote(remote(SPRING, "COMPLETED", 100, new BigDecimal("9")));

        service.sync(userId);

        assertThat(e.getCompletedAt()).isEqualTo(old);
        ArgumentCaptor<CourseEvidence> captor = ArgumentCaptor.forClass(CourseEvidence.class);
        verify(profileEvidenceClient).write(org.mockito.ArgumentMatchers.eq(userId), captor.capture());
        assertThat(captor.getValue().score()).isEqualByComparingTo("90.00");
        assertThat(captor.getValue().recordedAt()).isEqualTo(old);
    }

    @Test
    void hoanThanhNhungDiemNullKhongGhiBangChungVaGiuDongMo() {
        Enrollment e = enrollment(SPRING, EnrollmentStatus.ENROLLED, 0, null);
        open(e);
        remote(remote(SPRING, "COMPLETED", 100, null));

        service.sync(userId);

        assertThat(e.getStatus()).isEqualTo(EnrollmentStatus.COMPLETED);
        // Điểm chưa hợp lệ (có thể LMS chấm chậm): KHÔNG đánh dấu đồng bộ, giữ dòng mở để lần sau thử lại.
        assertThat(e.getEvidenceSyncedAt()).isNull();
        verifyNoInteractions(profileEvidenceClient);
    }

    @Test
    void diemNgoaiKhoangKhiHoanThanhKhongGhiBangChungVaGiuDongMo() {
        for (String bad : new String[] {"10.01", "-1"}) {
            Enrollment e = enrollment(SPRING, EnrollmentStatus.ENROLLED, 0, null);
            open(e);
            remote(remote(SPRING, "COMPLETED", 100, new BigDecimal(bad)));

            service.sync(userId);

            assertThat(e.getScore()).as("điểm %s", bad).isNull();
            // COMPLETED nhưng điểm ngoài 0..10: không ghi điểm, không đánh dấu đồng bộ (giữ dòng mở).
            assertThat(e.getEvidenceSyncedAt()).as("điểm %s", bad).isNull();
        }
        verifyNoInteractions(profileEvidenceClient);
    }

    @Test
    void haiLanSyncLienTiep_diemNullRoiHopLe_ghiBangChungONuaSau() {
        Enrollment e = enrollment(SPRING, EnrollmentStatus.ENROLLED, 0, null);
        open(e);
        // Lần 1: COMPLETED nhưng điểm null (LMS chấm chậm); lần 2: điểm đã hợp lệ.
        when(lmsCourseClient.enrollments(LMS_USER)).thenReturn(
                List.of(remote(SPRING, "COMPLETED", 100, null)),
                List.of(remote(SPRING, "COMPLETED", 100, new BigDecimal("8"))));

        service.sync(userId);
        assertThat(e.getStatus()).isEqualTo(EnrollmentStatus.COMPLETED);
        assertThat(e.getEvidenceSyncedAt()).as("sau lần 1 chưa ghi, giữ dòng mở").isNull();
        verifyNoInteractions(profileEvidenceClient);

        service.sync(userId);
        assertThat(e.getEvidenceSyncedAt()).as("sau lần 2 đã ghi bằng chứng").isNotNull();
        assertThat(e.getScore()).isEqualByComparingTo("80.00");
        ArgumentCaptor<CourseEvidence> captor = ArgumentCaptor.forClass(CourseEvidence.class);
        verify(profileEvidenceClient).write(org.mockito.ArgumentMatchers.eq(userId), captor.capture());
        assertThat(captor.getValue().score()).isEqualByComparingTo("80.00");
    }

    @Test
    void diemNgoaiKhoangKhongGhiDeDiemCoSan() {
        for (String bad : new String[] {"10.01", "-1"}) {
            Enrollment e = enrollment(SPRING, EnrollmentStatus.IN_PROGRESS, 30, new BigDecimal("50.00"));
            open(e);
            remote(remote(SPRING, "IN_PROGRESS", 60, new BigDecimal(bad)));

            service.sync(userId);

            assertThat(e.getScore()).as("điểm %s", bad).isEqualByComparingTo("50.00");
            assertThat(e.getProgress()).isEqualTo(60);
        }
        verifyNoInteractions(profileEvidenceClient);
    }

    @Test
    void diemNgoaiKhoangKhongGhiDeDiemCoSanKhiHoanThanh() {
        Enrollment e = enrollment(SPRING, EnrollmentStatus.ENROLLED, 0, new BigDecimal("50.00"));
        open(e);
        remote(remote(SPRING, "COMPLETED", 100, new BigDecimal("10.01")));

        service.sync(userId);

        assertThat(e.getScore()).isEqualByComparingTo("50.00");
        verifyNoInteractions(profileEvidenceClient);
    }

    @Test
    void khongHaTrangThaiDongDaHoanThanh() {
        Enrollment e = enrollment(SPRING, EnrollmentStatus.COMPLETED, 100, new BigDecimal("80.00"));
        e.setCompletedAt(Instant.parse("2026-01-01T00:00:00Z"));
        open(e);
        remote(remote(SPRING, "IN_PROGRESS", 20, null));

        service.sync(userId);

        assertThat(e.getStatus()).isEqualTo(EnrollmentStatus.COMPLETED);
        assertThat(e.getProgress()).isEqualTo(100);
    }

    @Test
    void trangThaiLaHoacTienDoSaiBoQuaDongDoNhungCapNhatDongKhac() {
        for (LmsEnrollment bad : List.of(
                remote(SPRING, "PAUSED", 50, null), remote(SPRING, "IN_PROGRESS", 150, null))) {
            Enrollment a = enrollment(SPRING, EnrollmentStatus.ENROLLED, 0, null);
            Enrollment b = enrollment(JAVA, EnrollmentStatus.ENROLLED, 0, null);
            open(a, b);
            remote(bad, remote(JAVA, "IN_PROGRESS", 25, null));

            service.sync(userId);

            assertThat(a.getStatus()).isEqualTo(EnrollmentStatus.ENROLLED);
            assertThat(a.getProgress()).isZero();
            assertThat(b.getStatus()).isEqualTo(EnrollmentStatus.IN_PROGRESS);
            assertThat(b.getProgress()).isEqualTo(25);
        }
    }

    @Test
    void lmsKhongTraKhoaCuaDongAGiuNguyenDongBVanCapNhat() {
        Enrollment a = enrollment(SPRING, EnrollmentStatus.ENROLLED, 0, null);
        Enrollment b = enrollment(JAVA, EnrollmentStatus.ENROLLED, 0, null);
        open(a, b);
        remote(remote(JAVA, "IN_PROGRESS", 25, null));

        service.sync(userId);

        assertThat(a.getStatus()).isEqualTo(EnrollmentStatus.ENROLLED);
        assertThat(a.getProgress()).isZero();
        assertThat(b.getProgress()).isEqualTo(25);
    }

    @Test
    void lmsTraTrungCourseIdDungPhanTuDau() {
        Enrollment e = enrollment(SPRING, EnrollmentStatus.ENROLLED, 0, null);
        open(e);
        remote(remote(SPRING, "IN_PROGRESS", 10, null), remote(SPRING, "IN_PROGRESS", 90, null));

        service.sync(userId);

        assertThat(e.getProgress()).isEqualTo(10);
    }

    @Test
    void identityLoiLanNguyenKhongGoiLmsKhongLuu() {
        open(enrollment(SPRING, EnrollmentStatus.ENROLLED, 0, null));
        RuntimeException boom = new RuntimeException("identity lỗi");
        when(identityClient.lmsUserId(userId)).thenThrow(boom);

        assertThatThrownBy(() -> service.sync(userId)).isSameAs(boom);

        verifyNoInteractions(lmsCourseClient, profileEvidenceClient);
        verify(enrollmentRepository, never()).save(any());
    }

    @Test
    void lmsLoiLanNguyenKhongLuuKhongGhiBangChung() {
        open(enrollment(SPRING, EnrollmentStatus.ENROLLED, 0, null));
        LearningException boom = new LearningException(LearningErrorCode.EXTERNAL_UNAVAILABLE);
        when(lmsCourseClient.enrollments(LMS_USER)).thenThrow(boom);

        assertThatThrownBy(() -> service.sync(userId)).isSameAs(boom);

        verify(enrollmentRepository, never()).save(any());
        verify(profileEvidenceClient, never()).write(any(), any());
    }

    @Test
    void khongCoAnhXaDungMaKhoaLamTieuDe() {
        Enrollment e = enrollment(SPRING, EnrollmentStatus.ENROLLED, 0, null);
        open(e);
        remote(remote(SPRING, "COMPLETED", 100, new BigDecimal("8")));
        when(mappingRepository.findByLmsCourseIdAndSkillId(SPRING, REST_API)).thenReturn(Optional.empty());

        service.sync(userId);

        ArgumentCaptor<CourseEvidence> captor = ArgumentCaptor.forClass(CourseEvidence.class);
        verify(profileEvidenceClient).write(org.mockito.ArgumentMatchers.eq(userId), captor.capture());
        assertThat(captor.getValue().title()).isEqualTo("Khoá LMS: " + SPRING);
    }

    // ---- móc lộ trình học (DT-03) ----

    @Test
    void reconcileCalledOnceAfterSync() {
        Enrollment a = enrollment(SPRING, EnrollmentStatus.ENROLLED, 0, null);
        Enrollment b = enrollment(JAVA, EnrollmentStatus.ENROLLED, 0, null);
        open(a, b);
        remote(remote(SPRING, "IN_PROGRESS", 10, null), remote(JAVA, "IN_PROGRESS", 20, null));

        service.sync(userId);

        InOrder order = inOrder(enrollmentRepository, learningPathReconciler);
        order.verify(enrollmentRepository, times(2)).save(any(Enrollment.class));
        order.verify(learningPathReconciler, times(1)).reconcile(userId);
        verify(learningPathReconciler, times(1)).reconcile(userId);
    }

    @Test
    void reconcileFailureDoesNotBreakSync() {
        Enrollment e = enrollment(SPRING, EnrollmentStatus.ENROLLED, 0, null);
        open(e);
        remote(remote(SPRING, "IN_PROGRESS", 40, null));
        doThrow(new IllegalStateException("reconcile lỗi")).when(learningPathReconciler).reconcile(userId);

        service.sync(userId);

        assertThat(e.getProgress()).isEqualTo(40);
        verify(learningPathReconciler).reconcile(userId);
    }

    @Test
    void noReconcileWhenNoOpenEnrollments() {
        when(enrollmentRepository.findOpenByUserId(userId)).thenReturn(List.of());

        service.sync(userId);

        verifyNoInteractions(learningPathReconciler);
    }

    // ---- refresh ----

    @Test
    void refreshTraKetQuaListSauKhiSync() {
        List<EnrollmentResponse> expected = List.of();
        when(enrollmentRepository.findOpenByUserId(userId)).thenReturn(List.of());
        when(enrollmentService.list(userId)).thenReturn(expected);

        List<EnrollmentResponse> actual = service.refresh(userId);

        assertThat(actual).isSameAs(expected);
        InOrder order = inOrder(enrollmentRepository, enrollmentService);
        order.verify(enrollmentRepository).findOpenByUserId(userId);
        order.verify(enrollmentService).list(userId);
    }

    // ---- Hỗ trợ ----

    private Enrollment enrollment(String courseId, EnrollmentStatus status, int progress, BigDecimal score) {
        Enrollment e = new Enrollment();
        e.setId(UUID.randomUUID());
        e.setUserId(userId);
        e.setLmsCourseId(courseId);
        e.setSkillId(REST_API);
        e.setStatus(status);
        e.setProgress(progress);
        e.setScore(score);
        e.setEnrolledAt(Instant.now());
        return e;
    }

    private void open(Enrollment... rows) {
        when(enrollmentRepository.findOpenByUserId(userId)).thenReturn(List.of(rows));
    }

    private static LmsEnrollment remote(String courseId, String status, int progress, BigDecimal score) {
        return new LmsEnrollment(LMS_USER, courseId, progress, score, status, Instant.now());
    }

    private void remote(LmsEnrollment... rows) {
        when(lmsCourseClient.enrollments(LMS_USER)).thenReturn(List.of(rows));
    }
}
