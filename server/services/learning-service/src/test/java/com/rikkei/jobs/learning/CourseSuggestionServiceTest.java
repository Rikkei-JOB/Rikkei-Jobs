package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.rikkei.jobs.learning.client.LmsCourse;
import com.rikkei.jobs.learning.client.LmsCourseClient;
import com.rikkei.jobs.learning.dto.response.CourseOptionResponse;
import com.rikkei.jobs.learning.dto.response.CourseSuggestionItemResponse;
import com.rikkei.jobs.learning.dto.response.CourseSuggestionResponse;
import com.rikkei.jobs.learning.dto.response.GapAnalysisResponse;
import com.rikkei.jobs.learning.dto.response.GapItemResponse;
import com.rikkei.jobs.learning.dto.response.SkillRefResponse;
import com.rikkei.jobs.learning.dto.response.TargetResponse;
import com.rikkei.jobs.learning.entity.Enrollment;
import com.rikkei.jobs.learning.entity.EnrollmentStatus;
import com.rikkei.jobs.learning.entity.SkillCourseMapping;
import com.rikkei.jobs.learning.entity.SkillLevel;
import com.rikkei.jobs.learning.entity.TargetType;
import com.rikkei.jobs.learning.exception.LearningErrorCode;
import com.rikkei.jobs.learning.exception.LearningException;
import com.rikkei.jobs.learning.mapper.CourseSuggestionMapper;
import com.rikkei.jobs.learning.repository.EnrollmentRepository;
import com.rikkei.jobs.learning.repository.SkillCourseMappingRepository;
import com.rikkei.jobs.learning.service.GapAnalysisService;
import com.rikkei.jobs.learning.service.impl.CourseSuggestionServiceImpl;
import com.rikkei.jobs.learning.util.GapPriority;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Kiểm thử thuần Mockito cho {@link CourseSuggestionServiceImpl}: biên bậc, dữ liệu LMS thiếu, ghi danh, lỗi. */
class CourseSuggestionServiceTest {

    private static final String AUTH = "Bearer abc";
    private static final UUID SKILL_X = UUID.randomUUID();
    private static final UUID SKILL_Y = UUID.randomUUID();

    private final UUID userId = UUID.randomUUID();
    private final TargetResponse target =
            new TargetResponse(TargetType.POSITION, UUID.randomUUID(), "Java Backend Fresher");

    private GapAnalysisService gapService;
    private SkillCourseMappingRepository mappingRepo;
    private EnrollmentRepository enrollmentRepo;
    private LmsCourseClient lmsClient;
    private CourseSuggestionServiceImpl service;

    @BeforeEach
    void setUp() {
        gapService = mock(GapAnalysisService.class);
        mappingRepo = mock(SkillCourseMappingRepository.class);
        enrollmentRepo = mock(EnrollmentRepository.class);
        lmsClient = mock(LmsCourseClient.class);
        service = new CourseSuggestionServiceImpl(
                gapService, mappingRepo, enrollmentRepo, lmsClient, new CourseSuggestionMapper());
        when(enrollmentRepo.findByUserIdOrderByEnrolledAtDesc(userId)).thenReturn(List.of());
    }

    // ---- Biên bậc ----

    @Test
    void khoaBasicFairDuocGoiYTaiCacDiemBienDuoi70() {
        for (String score : List.of("0", "39.99", "40.00", "69.99")) {
            assertThat(coursesAt(score, SkillLevel.BASIC, SkillLevel.FAIR)).as("điểm %s", score).hasSize(1);
        }
        for (String score : List.of("70.00", "85.00")) {
            assertThat(coursesAt(score, SkillLevel.BASIC, SkillLevel.FAIR)).as("điểm %s", score).isEmpty();
        }
    }

    @Test
    void khoaFairGoodChiHienTuBac40DenDuoi85() {
        assertThat(coursesAt("39.99", SkillLevel.FAIR, SkillLevel.GOOD)).isEmpty();
        for (String score : List.of("40.00", "69.99", "70.00", "84.99")) {
            assertThat(coursesAt(score, SkillLevel.FAIR, SkillLevel.GOOD)).as("điểm %s", score).hasSize(1);
        }
        assertThat(coursesAt("85.00", SkillLevel.FAIR, SkillLevel.GOOD)).isEmpty();
    }

    @Test
    void khoaGoodExcellentChiHienTuBac70() {
        assertThat(coursesAt("69.99", SkillLevel.GOOD, SkillLevel.EXCELLENT)).isEmpty();
        assertThat(coursesAt("70.00", SkillLevel.GOOD, SkillLevel.EXCELLENT)).hasSize(1);
        assertThat(coursesAt("85.00", SkillLevel.GOOD, SkillLevel.EXCELLENT)).hasSize(1);
    }

    @Test
    void levelCuaItemBangSkillLevelFromScore() {
        stubGap(gapItem(SKILL_X, "A", "39.99"), gapItem(SKILL_Y, "B", "40.00"));
        when(mappingRepo.findBySkillIdIn(anyCollection())).thenReturn(List.of());

        CourseSuggestionResponse response = service.suggestions(userId, AUTH);

        assertThat(response.items().get(0).level()).isEqualTo(SkillLevel.BASIC);
        assertThat(response.items().get(1).level()).isEqualTo(SkillLevel.FAIR);
    }

    @Test
    void currentNullDuocCoiLaBasicKhongNem500() {
        // current null (hiếm, do dữ liệu khảo thí thiếu): coi như BASIC, vẫn trả khoá, không ném 500.
        GapItemResponse item = new GapItemResponse(
                new SkillRefResponse(SKILL_X, "A", "Tên A"), true, 60, null, BigDecimal.valueOf(60),
                GapPriority.HIGH);
        when(gapService.analyze(userId, AUTH, null))
                .thenReturn(new GapAnalysisResponse(target, 0, List.of(item)));
        when(mappingRepo.findBySkillIdIn(anyCollection()))
                .thenReturn(List.of(mapping(SKILL_X, "C1", SkillLevel.BASIC, SkillLevel.FAIR)));
        when(lmsClient.courses()).thenReturn(List.of(lmsCourse("C1", "Một")));

        CourseSuggestionResponse response = service.suggestions(userId, AUTH);

        assertThat(response.items().get(0).level()).isEqualTo(SkillLevel.BASIC);
        assertThat(response.items().get(0).courses())
                .extracting(CourseOptionResponse::lmsCourseId).containsExactly("C1");
    }

    @Test
    void currentNgoaiKhoangTrenCoiLaExcellentKhongNem500() {
        // current > 100 (bất thường): coi như EXCELLENT, không ném 500.
        stubGap(gapItem(SKILL_X, "A", "150"));
        when(mappingRepo.findBySkillIdIn(anyCollection())).thenReturn(List.of());

        CourseSuggestionResponse response = service.suggestions(userId, AUTH);

        assertThat(response.items().get(0).level()).isEqualTo(SkillLevel.EXCELLENT);
    }

    // ---- Nội dung khoá ----

    @Test
    void tenLayTuLmsConGoiYBacLayTuMapping() {
        stubGap(gapItem(SKILL_X, "A", "10"));
        SkillCourseMapping m = mapping(SKILL_X, "C1", SkillLevel.BASIC, SkillLevel.GOOD);
        when(mappingRepo.findBySkillIdIn(anyCollection())).thenReturn(List.of(m));
        when(lmsClient.courses()).thenReturn(List.of(lmsCourse("C1", "Tên từ LMS")));

        CourseOptionResponse option = service.suggestions(userId, AUTH).items().get(0).courses().get(0);

        assertThat(option.lmsCourseId()).isEqualTo("C1");
        assertThat(option.name()).isEqualTo("Tên từ LMS").isNotEqualTo(m.getCourseName());
        assertThat(option.lessonHint()).isEqualTo(m.getLessonHint());
        assertThat(option.levelFrom()).isEqualTo(SkillLevel.BASIC);
        assertThat(option.levelTo()).isEqualTo(SkillLevel.GOOD);
    }

    @Test
    void khoaThieuTrenMockBiBoVaKhongNemLoi() {
        stubGap(gapItem(SKILL_X, "A", "10"));
        when(mappingRepo.findBySkillIdIn(anyCollection())).thenReturn(List.of(
                mapping(SKILL_X, "C1", SkillLevel.BASIC, SkillLevel.GOOD),
                mapping(SKILL_X, "C2", SkillLevel.BASIC, SkillLevel.GOOD)));
        when(lmsClient.courses()).thenReturn(List.of(lmsCourse("C2", "Hai")));

        List<CourseOptionResponse> courses = service.suggestions(userId, AUTH).items().get(0).courses();
        assertThat(courses).extracting(CourseOptionResponse::lmsCourseId).containsExactly("C2");

        when(lmsClient.courses()).thenReturn(List.of(lmsCourse("KHAC", "Khác")));
        CourseSuggestionResponse none = service.suggestions(userId, AUTH);
        assertThat(none.items()).hasSize(1);
        assertThat(none.items().get(0).courses()).isEmpty();
    }

    @Test
    void kyNangKhongCoMappingVanCoMatVoiCoursesRong() {
        stubGap(gapItem(SKILL_X, "A", "10"), gapItem(SKILL_Y, "B", "10"));
        when(mappingRepo.findBySkillIdIn(anyCollection()))
                .thenReturn(List.of(mapping(SKILL_Y, "C1", SkillLevel.BASIC, SkillLevel.GOOD)));
        when(lmsClient.courses()).thenReturn(List.of(lmsCourse("C1", "Một")));

        CourseSuggestionResponse response = service.suggestions(userId, AUTH);

        assertThat(response.items()).hasSize(2);
        assertThat(response.items().get(0).courses()).isEmpty();
        assertThat(response.items().get(1).courses()).hasSize(1);
    }

    @Test
    void giuThuTuItemVaThuTuKhoaTheoMock() {
        stubGap(gapItem(SKILL_X, "A", "10"), gapItem(SKILL_Y, "B", "10"));
        // Thứ tự mapping: C3, C1, C2; thứ tự trên mock: C1, C2, C3.
        when(mappingRepo.findBySkillIdIn(anyCollection())).thenReturn(List.of(
                mapping(SKILL_X, "C3", SkillLevel.BASIC, SkillLevel.GOOD),
                mapping(SKILL_X, "C1", SkillLevel.BASIC, SkillLevel.GOOD),
                mapping(SKILL_X, "C2", SkillLevel.BASIC, SkillLevel.GOOD)));
        when(lmsClient.courses()).thenReturn(List.of(
                lmsCourse("C1", "Một"), lmsCourse("C2", "Hai"), lmsCourse("C3", "Ba")));

        CourseSuggestionResponse response = service.suggestions(userId, AUTH);

        assertThat(response.items()).extracting(i -> i.skill().code()).containsExactly("A", "B");
        assertThat(response.items().get(0).courses())
                .extracting(CourseOptionResponse::lmsCourseId)
                .containsExactly("C1", "C2", "C3");
    }

    // ---- Ghi danh ----

    @Test
    void ganGhiDanhDungKhoaVaKhoaKhongGhiDanhThiNull() {
        stubGap(gapItem(SKILL_X, "A", "10"));
        when(mappingRepo.findBySkillIdIn(anyCollection())).thenReturn(List.of(
                mapping(SKILL_X, "A1", SkillLevel.BASIC, SkillLevel.GOOD),
                mapping(SKILL_X, "B1", SkillLevel.BASIC, SkillLevel.GOOD)));
        when(lmsClient.courses()).thenReturn(List.of(lmsCourse("A1", "A"), lmsCourse("B1", "B")));
        when(enrollmentRepo.findByUserIdOrderByEnrolledAtDesc(userId))
                .thenReturn(List.of(enrollment("A1", SKILL_X, EnrollmentStatus.IN_PROGRESS, 40)));

        List<CourseOptionResponse> courses = service.suggestions(userId, AUTH).items().get(0).courses();

        assertThat(courses.get(0).enrollment()).isNotNull();
        assertThat(courses.get(0).enrollment().status()).isEqualTo(EnrollmentStatus.IN_PROGRESS);
        assertThat(courses.get(0).enrollment().progress()).isEqualTo(40);
        assertThat(courses.get(0).enrollment().skillId()).isEqualTo(SKILL_X);
        assertThat(courses.get(1).enrollment()).isNull();
    }

    @Test
    void khoaPhuHaiKyNangThiCaHaiItemCungGhiDanhVoiSkillIdX() {
        stubGap(gapItem(SKILL_X, "A", "10"), gapItem(SKILL_Y, "B", "10"));
        when(mappingRepo.findBySkillIdIn(anyCollection())).thenReturn(List.of(
                mapping(SKILL_X, "A1", SkillLevel.BASIC, SkillLevel.GOOD),
                mapping(SKILL_Y, "A1", SkillLevel.BASIC, SkillLevel.GOOD)));
        when(lmsClient.courses()).thenReturn(List.of(lmsCourse("A1", "A")));
        when(enrollmentRepo.findByUserIdOrderByEnrolledAtDesc(userId))
                .thenReturn(List.of(enrollment("A1", SKILL_X, EnrollmentStatus.IN_PROGRESS, 40)));

        CourseSuggestionResponse response = service.suggestions(userId, AUTH);

        for (CourseSuggestionItemResponse item : response.items()) {
            assertThat(item.courses()).hasSize(1);
            assertThat(item.courses().get(0).enrollment()).isNotNull();
            assertThat(item.courses().get(0).enrollment().skillId()).isEqualTo(SKILL_X);
        }
    }

    @Test
    void chiTraGhiDanhCuaNguoiGoiVaChiGoiMotLan() {
        stubGap(gapItem(SKILL_X, "A", "10"), gapItem(SKILL_Y, "B", "10"));
        when(mappingRepo.findBySkillIdIn(anyCollection())).thenReturn(List.of(
                mapping(SKILL_X, "A1", SkillLevel.BASIC, SkillLevel.GOOD),
                mapping(SKILL_Y, "A2", SkillLevel.BASIC, SkillLevel.GOOD)));
        when(lmsClient.courses()).thenReturn(List.of(lmsCourse("A1", "A"), lmsCourse("A2", "B")));

        service.suggestions(userId, AUTH);

        verify(enrollmentRepo, times(1)).findByUserIdOrderByEnrolledAtDesc(userId);
    }

    @Test
    void traMappingMotLanVoiDungTapSkillId() {
        stubGap(gapItem(SKILL_X, "A", "10"), gapItem(SKILL_Y, "B", "10"));
        when(mappingRepo.findBySkillIdIn(anyCollection())).thenReturn(List.of());

        service.suggestions(userId, AUTH);

        @SuppressWarnings("unchecked")
        org.mockito.ArgumentCaptor<java.util.Collection<UUID>> captor =
                org.mockito.ArgumentCaptor.forClass(java.util.Collection.class);
        verify(mappingRepo, times(1)).findBySkillIdIn(captor.capture());
        assertThat(new HashSet<>(captor.getValue())).isEqualTo(Set.of(SKILL_X, SKILL_Y));
    }

    // ---- Gọi LMS ----

    @Test
    void khongGoiLmsKhiItemsRong() {
        when(gapService.analyze(userId, AUTH, null)).thenReturn(new GapAnalysisResponse(target, 100, List.of()));

        CourseSuggestionResponse response = service.suggestions(userId, AUTH);

        assertThat(response.items()).isEmpty();
        assertThat(response.target()).isEqualTo(target);
        verifyNoInteractions(lmsClient);
    }

    @Test
    void khongGoiLmsKhiKhongMappingNaoKhopBac() {
        stubGap(gapItem(SKILL_X, "A", "90"), gapItem(SKILL_Y, "B", "10"));
        when(mappingRepo.findBySkillIdIn(anyCollection())).thenReturn(List.of(
                mapping(SKILL_X, "C1", SkillLevel.BASIC, SkillLevel.GOOD),
                mapping(SKILL_Y, "C2", SkillLevel.GOOD, SkillLevel.EXCELLENT)));

        CourseSuggestionResponse response = service.suggestions(userId, AUTH);

        verify(lmsClient, never()).courses();
        assertThat(response.items()).hasSize(2);
        assertThat(response.items()).allMatch(i -> i.courses().isEmpty());
    }

    @Test
    void goiLmsDungMotLanKhiCoKhoaKhop() {
        stubGap(gapItem(SKILL_X, "A", "10"), gapItem(SKILL_Y, "B", "10"));
        when(mappingRepo.findBySkillIdIn(anyCollection())).thenReturn(List.of(
                mapping(SKILL_X, "C1", SkillLevel.BASIC, SkillLevel.GOOD),
                mapping(SKILL_Y, "C2", SkillLevel.BASIC, SkillLevel.GOOD)));
        when(lmsClient.courses()).thenReturn(List.of(lmsCourse("C1", "Một"), lmsCourse("C2", "Hai")));

        service.suggestions(userId, AUTH);

        verify(lmsClient, times(1)).courses();
    }

    @Test
    void chuyenTiepAuthorizationChoGapService() {
        when(gapService.analyze(userId, AUTH, null)).thenReturn(new GapAnalysisResponse(target, 100, List.of()));

        service.suggestions(userId, AUTH);

        verify(gapService).analyze(userId, AUTH, null);
    }

    // ---- suggestionsFor (DT-03 dùng lại kết quả phân tích đã có) ----

    @Test
    void suggestionsForDoesNotCallGapAnalysis() {
        GapAnalysisResponse gap = new GapAnalysisResponse(target, 0, List.of(gapItem(SKILL_X, "A", "10")));
        when(mappingRepo.findBySkillIdIn(anyCollection()))
                .thenReturn(List.of(mapping(SKILL_X, "C1", SkillLevel.BASIC, SkillLevel.GOOD)));
        when(lmsClient.courses()).thenReturn(List.of(lmsCourse("C1", "Một")));

        CourseSuggestionResponse response = service.suggestionsFor(userId, gap);

        assertThat(response.items()).hasSize(1);
        verifyNoInteractions(gapService);
    }

    @Test
    void suggestionsForMatchesSuggestionsForSameGap() {
        GapAnalysisResponse gap = new GapAnalysisResponse(
                target, 0, List.of(gapItem(SKILL_X, "A", "10"), gapItem(SKILL_Y, "B", "50")));
        when(gapService.analyze(userId, AUTH, null)).thenReturn(gap);
        when(mappingRepo.findBySkillIdIn(anyCollection())).thenReturn(List.of(
                mapping(SKILL_X, "C1", SkillLevel.BASIC, SkillLevel.GOOD),
                mapping(SKILL_Y, "C2", SkillLevel.BASIC, SkillLevel.GOOD)));
        when(lmsClient.courses()).thenReturn(List.of(lmsCourse("C1", "Một"), lmsCourse("C2", "Hai")));

        CourseSuggestionResponse viaSuggestions = service.suggestions(userId, AUTH);
        CourseSuggestionResponse viaSuggestionsFor = service.suggestionsFor(userId, gap);

        assertThat(viaSuggestionsFor).isEqualTo(viaSuggestions);
    }

    // ---- Lỗi ----

    @Test
    void loiTargetNotSetTruyenNguyenVaKhongDungMappingHayLms() {
        LearningException error = new LearningException(LearningErrorCode.TARGET_NOT_SET);
        when(gapService.analyze(eq(userId), eq(AUTH), eq(null))).thenThrow(error);

        assertThatThrownBy(() -> service.suggestions(userId, AUTH)).isSameAs(error);

        verifyNoInteractions(mappingRepo, lmsClient);
    }

    @Test
    void lmsLoiKhiCoKhoaKhopThiNemLaiKhongTraRongGia() {
        stubGap(gapItem(SKILL_X, "A", "10"));
        when(mappingRepo.findBySkillIdIn(anyCollection()))
                .thenReturn(List.of(mapping(SKILL_X, "C1", SkillLevel.BASIC, SkillLevel.GOOD)));
        LearningException error = new LearningException(LearningErrorCode.EXTERNAL_UNAVAILABLE);
        when(lmsClient.courses()).thenThrow(error);

        assertThatThrownBy(() -> service.suggestions(userId, AUTH)).isSameAs(error);
    }

    // ---- Hỗ trợ ----

    /** Một kỹ năng thiếu với điểm {@code score}, một mapping [from, to]; trả danh sách khoá gợi ý. */
    private List<CourseOptionResponse> coursesAt(String score, SkillLevel from, SkillLevel to) {
        stubGap(gapItem(SKILL_X, "A", score));
        when(mappingRepo.findBySkillIdIn(anyCollection())).thenReturn(List.of(mapping(SKILL_X, "C1", from, to)));
        when(lmsClient.courses()).thenReturn(List.of(lmsCourse("C1", "Một")));
        return service.suggestions(userId, AUTH).items().get(0).courses();
    }

    private void stubGap(GapItemResponse... items) {
        when(gapService.analyze(userId, AUTH, null)).thenReturn(new GapAnalysisResponse(target, 0, List.of(items)));
    }

    private static GapItemResponse gapItem(UUID skillId, String code, String current) {
        BigDecimal cur = new BigDecimal(current);
        return new GapItemResponse(
                new SkillRefResponse(skillId, code, "Tên " + code),
                true,
                60,
                cur,
                BigDecimal.valueOf(60).subtract(cur).max(BigDecimal.ONE),
                GapPriority.HIGH);
    }

    private static SkillCourseMapping mapping(UUID skillId, String courseId, SkillLevel from, SkillLevel to) {
        SkillCourseMapping m = new SkillCourseMapping();
        m.setId(UUID.randomUUID());
        m.setSkillId(skillId);
        m.setLmsCourseId(courseId);
        m.setCourseName("Tên dự phòng");
        m.setLessonHint("Gợi ý bài học " + courseId);
        m.setLevelFrom(from);
        m.setLevelTo(to);
        return m;
    }

    private static LmsCourse lmsCourse(String id, String name) {
        return new LmsCourse(id, name, List.of(), "BEGINNER");
    }

    private Enrollment enrollment(String courseId, UUID skillId, EnrollmentStatus status, int progress) {
        Enrollment e = new Enrollment();
        e.setId(UUID.randomUUID());
        e.setUserId(userId);
        e.setLmsCourseId(courseId);
        e.setSkillId(skillId);
        e.setStatus(status);
        e.setProgress(progress);
        e.setEnrolledAt(Instant.now());
        return e;
    }
}
