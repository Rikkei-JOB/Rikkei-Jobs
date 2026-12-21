package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.common.dto.response.PageResponse;
import com.rikkei.jobs.learning.client.CatalogSkill;
import com.rikkei.jobs.learning.client.SkillCatalogClient;
import com.rikkei.jobs.learning.dto.response.UpskillingRowResponse;
import com.rikkei.jobs.learning.dto.response.UpskillingSummaryResponse;
import com.rikkei.jobs.learning.entity.CandidateCohort;
import com.rikkei.jobs.learning.entity.EnrollmentStatus;
import com.rikkei.jobs.learning.entity.TargetType;
import com.rikkei.jobs.learning.exception.LearningErrorCode;
import com.rikkei.jobs.learning.exception.LearningException;
import com.rikkei.jobs.learning.mapper.UpskillingMapper;
import com.rikkei.jobs.learning.repository.CandidateCohortRepository;
import com.rikkei.jobs.learning.repository.UpskillingQueryRepository;
import com.rikkei.jobs.learning.repository.UpskillingQueryRepository.EnrollmentRow;
import com.rikkei.jobs.learning.repository.UpskillingQueryRepository.GapRow;
import com.rikkei.jobs.learning.repository.UpskillingQueryRepository.MissingSkillCount;
import com.rikkei.jobs.learning.repository.UpskillingQueryRepository.TargetRow;
import com.rikkei.jobs.learning.repository.UpskillingQueryRepository.UserPage;
import com.rikkei.jobs.learning.service.UpskillingService;
import com.rikkei.jobs.learning.service.impl.UpskillingServiceImpl;
import com.rikkei.jobs.learning.util.UpskillingFilter;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

class UpskillingServiceTest {

    private UpskillingQueryRepository repository;
    private CandidateCohortRepository cohortRepository;
    private SkillCatalogClient catalog;
    private UpskillingServiceImpl service;

    @BeforeEach
    void setUp() {
        repository = Mockito.mock(UpskillingQueryRepository.class);
        cohortRepository = Mockito.mock(CandidateCohortRepository.class);
        catalog = Mockito.mock(SkillCatalogClient.class);
        service = new UpskillingServiceImpl(repository, cohortRepository, catalog, new UpskillingMapper());
    }

    private static CandidateCohort cohort(UUID id, String name) {
        CandidateCohort c = new CandidateCohort();
        c.setUserId(id);
        c.setFullName(name);
        c.setClassCode("LOP-1");
        c.setCourseName("Khoa A");
        c.setSyncedAt(Instant.now());
        return c;
    }

    private static EnrollmentRow enr(UUID user, String course, String status) {
        return new EnrollmentRow(user, course, UUID.randomUUID(), status, 10, null, Instant.now());
    }

    private static Map<UUID, CatalogSkill> cat(Object... pairs) {
        Map<UUID, CatalogSkill> m = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            UUID id = (UUID) pairs[i];
            m.put(id, new CatalogSkill(id, "C" + i, (String) pairs[i + 1]));
        }
        return m;
    }

    /** Dựng một trang một người với dữ liệu tối thiểu. */
    private UUID onePerson(List<EnrollmentRow> enrollments, List<GapRow> gaps, TargetRow target) {
        UUID u = UUID.randomUUID();
        when(repository.findUserPage(any(), Mockito.anyInt(), Mockito.anyInt()))
                .thenReturn(new UserPage(List.of(u), 1));
        when(cohortRepository.findAllById(anyCollection())).thenReturn(List.of(cohort(u, "An")));
        when(repository.enrollmentsByUser(anyCollection())).thenReturn(Map.of(u, enrollments));
        when(repository.targetsByUser(anyCollection())).thenReturn(target == null ? Map.of() : Map.of(u, target));
        when(repository.gapsByUser(anyCollection())).thenReturn(gaps.isEmpty() ? Map.of() : Map.of(u, gaps));
        when(repository.courseNamesByLmsCourseId(anyCollection())).thenReturn(Map.of());
        return u;
    }

    @Test
    void rejectsPageBelowOne() {
        assertThatThrownBy(() -> service.list(null, null, null, null, 0, 20))
                .isInstanceOf(BadRequestException.class);
        verifyNoInteractions(repository);
    }

    @Test
    void rejectsSizeOver100() {
        assertThatThrownBy(() -> service.list(null, null, null, null, 1, 101))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.list(null, null, null, null, 1, 0))
                .isInstanceOf(BadRequestException.class);
        verifyNoInteractions(repository);
    }

    @Test
    void rejectsUnknownStatus() {
        assertThatThrownBy(() -> service.list(null, null, "DONE", null, 1, 20))
                .isInstanceOf(BadRequestException.class);
        verifyNoInteractions(repository);
    }

    @Test
    void rejectsMalformedSkillId() {
        assertThatThrownBy(() -> service.list(null, null, null, "khong-phai-uuid", 1, 20))
                .isInstanceOf(BadRequestException.class);
        verifyNoInteractions(repository);
    }

    @Test
    void blankFiltersMeanNoFilter() {
        when(repository.findUserPage(any(), Mockito.anyInt(), Mockito.anyInt()))
                .thenReturn(new UserPage(List.of(), 0));

        service.list("  ", "", " ", "", 1, 20);

        ArgumentCaptor<UpskillingFilter> cap = ArgumentCaptor.forClass(UpskillingFilter.class);
        verify(repository).findUserPage(cap.capture(), eq(1), eq(20));
        assertThat(cap.getValue()).isEqualTo(new UpskillingFilter(null, null, null, null));

        service.list(" Khoa A ", " L1 ", "completed", null, 1, 20);
        verify(repository, Mockito.times(2)).findUserPage(cap.capture(), eq(1), eq(20));
        assertThat(cap.getValue())
                .isEqualTo(new UpskillingFilter("Khoa A", "L1", EnrollmentStatus.COMPLETED, null));
    }

    @Test
    void emptyPageSkipsCatalog() {
        when(repository.findUserPage(any(), Mockito.anyInt(), Mockito.anyInt()))
                .thenReturn(new UserPage(List.of(), 7));

        PageResponse<UpskillingRowResponse> r = service.list(null, null, null, null, 3, 5);

        assertThat(r.items()).isEmpty();
        assertThat(r.total()).isEqualTo(7);
        assertThat(r.page()).isEqualTo(3);
        assertThat(r.size()).isEqualTo(5);
        verifyNoInteractions(catalog);
        verify(repository, never()).enrollmentsByUser(anyCollection());
    }

    @Test
    void statusFilterDoesNotHideOtherEnrollments() {
        UUID u = onePerson(
                List.of(enr(UUID.randomUUID(), "L1", "COMPLETED"), enr(UUID.randomUUID(), "L2", "IN_PROGRESS")),
                List.of(),
                null);
        when(catalog.catalog()).thenReturn(Map.of());

        PageResponse<UpskillingRowResponse> r = service.list(null, null, "COMPLETED", null, 1, 20);

        assertThat(r.items()).hasSize(1);
        assertThat(r.items().get(0).enrollments()).hasSize(2);
        assertThat(r.items().get(0).candidate().userId()).isEqualTo(u);
    }

    @Test
    void missingSkillsOnlyGapAboveZeroSortedByGapThenName() {
        UUID s1 = UUID.randomUUID();
        UUID s2 = UUID.randomUUID();
        UUID s3 = UUID.randomUUID();
        UUID s4 = UUID.randomUUID();
        UUID[] holder = new UUID[1];
        UUID u = onePerson(List.of(), List.of(), null);
        holder[0] = u;
        when(repository.gapsByUser(anyCollection()))
                .thenReturn(Map.of(u, List.of(
                        new GapRow(u, s1, new BigDecimal("10.00")),
                        new GapRow(u, s2, new BigDecimal("30.00")),
                        new GapRow(u, s3, new BigDecimal("10.00")),
                        new GapRow(u, s4, new BigDecimal("0.00")))));
        when(catalog.catalog()).thenReturn(cat(s1, "Zeta", s2, "Mid", s3, "Alpha", s4, "Done"));

        UpskillingRowResponse row = service.list(null, null, null, null, 1, 20).items().get(0);

        assertThat(row.missingSkills()).extracting(m -> m.name()).containsExactly("Mid", "Alpha", "Zeta");
    }

    @Test
    void readinessNullWithoutSnapshot() {
        onePerson(List.of(), List.of(), null);
        when(catalog.catalog()).thenReturn(Map.of());

        UpskillingRowResponse row = service.list(null, null, null, null, 1, 20).items().get(0);

        assertThat(row.readiness()).isNull();
        assertThat(row.target()).isNull();
        assertThat(row.missingSkills()).isEmpty();
    }

    @Test
    void readinessMatchesGapCalculatorRounding() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID c = UUID.randomUUID();
        UUID u = onePerson(List.of(), List.of(), new TargetRow(null, TargetType.POSITION, UUID.randomUUID(), "Dev"));
        when(catalog.catalog()).thenReturn(Map.of());

        when(repository.gapsByUser(anyCollection()))
                .thenReturn(Map.of(u, List.of(
                        new GapRow(u, a, BigDecimal.ZERO),
                        new GapRow(u, b, BigDecimal.TEN),
                        new GapRow(u, c, BigDecimal.TEN))));
        assertThat(service.list(null, null, null, null, 1, 20).items().get(0).readiness()).isEqualTo(33);

        when(repository.gapsByUser(anyCollection()))
                .thenReturn(Map.of(u, List.of(
                        new GapRow(u, a, BigDecimal.ZERO),
                        new GapRow(u, b, BigDecimal.ZERO),
                        new GapRow(u, c, BigDecimal.TEN))));
        UpskillingRowResponse row = service.list(null, null, null, null, 1, 20).items().get(0);
        assertThat(row.readiness()).isEqualTo(67);
        assertThat(row.target().name()).isEqualTo("Dev");
    }

    @Test
    void keepsPageOrder() {
        UUID u1 = UUID.randomUUID();
        UUID u2 = UUID.randomUUID();
        UUID u3 = UUID.randomUUID();
        when(repository.findUserPage(any(), Mockito.anyInt(), Mockito.anyInt()))
                .thenReturn(new UserPage(List.of(u3, u1, u2), 3));
        // findAllById trả thứ tự khác, và thiếu u2 (đã mất khỏi DB)
        when(cohortRepository.findAllById(anyCollection()))
                .thenReturn(List.of(cohort(u1, "B"), cohort(u3, "A")));
        when(repository.enrollmentsByUser(anyCollection())).thenReturn(Map.of());
        when(repository.targetsByUser(anyCollection())).thenReturn(Map.of());
        when(repository.gapsByUser(anyCollection())).thenReturn(Map.of());
        when(repository.courseNamesByLmsCourseId(anyCollection())).thenReturn(Map.of());
        when(catalog.catalog()).thenReturn(Map.of());

        PageResponse<UpskillingRowResponse> r = service.list(null, null, null, null, 1, 20);

        assertThat(r.items()).extracting(x -> x.candidate().userId()).containsExactly(u3, u1);
        assertThat(r.total()).isEqualTo(3);
    }

    @Test
    void summaryTop5TieBreaksByName() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID c = UUID.randomUUID();
        when(repository.countLearning()).thenReturn(4L);
        when(repository.countCompleted()).thenReturn(2L);
        when(repository.missingSkillCounts()).thenReturn(List.of(
                new MissingSkillCount(a, 3), new MissingSkillCount(b, 3), new MissingSkillCount(c, 5)));
        when(catalog.catalog()).thenReturn(cat(a, "beta", b, "Alpha", c, "Zed"));

        UpskillingSummaryResponse s = service.summary();

        assertThat(s.learningCount()).isEqualTo(4);
        assertThat(s.completedCount()).isEqualTo(2);
        assertThat(s.topMissingSkills()).extracting(t -> t.name()).containsExactly("Zed", "Alpha", "beta");
    }

    @Test
    void summaryLimitsToFive() {
        List<MissingSkillCount> counts = new ArrayList<>();
        Map<UUID, CatalogSkill> m = new LinkedHashMap<>();
        for (int i = 0; i < 7; i++) {
            UUID id = UUID.randomUUID();
            counts.add(new MissingSkillCount(id, 10 - i));
            m.put(id, new CatalogSkill(id, "C" + i, "S" + i));
        }
        when(repository.missingSkillCounts()).thenReturn(counts);
        when(catalog.catalog()).thenReturn(m);

        assertThat(service.summary().topMissingSkills()).hasSize(5);
    }

    @Test
    void summarySkipsCatalogWhenNoMissingSkills() {
        when(repository.missingSkillCounts()).thenReturn(List.of());

        assertThat(service.summary().topMissingSkills()).isEmpty();
        verifyNoInteractions(catalog);
    }

    /** Dữ liệu giả theo userId: cohort, một ghi danh, một dòng thiếu kỹ năng cho mọi người được hỏi. */
    private void stubDataFor(List<UUID> allIds, UUID skill) {
        when(cohortRepository.findAllById(anyCollection())).thenAnswer(inv -> {
            List<CandidateCohort> out = new ArrayList<>();
            for (Object o : (java.util.Collection<?>) inv.getArgument(0)) {
                out.add(cohort((UUID) o, "N" + allIds.indexOf(o)));
            }
            return out;
        });
        when(repository.enrollmentsByUser(anyCollection())).thenAnswer(inv -> {
            Map<UUID, List<EnrollmentRow>> out = new LinkedHashMap<>();
            for (Object o : (java.util.Collection<?>) inv.getArgument(0)) {
                out.put((UUID) o, List.of(new EnrollmentRow(
                        (UUID) o, "L1", UUID.nameUUIDFromBytes(o.toString().getBytes()), "IN_PROGRESS", 10, null,
                        Instant.EPOCH)));
            }
            return out;
        });
        when(repository.targetsByUser(anyCollection())).thenReturn(Map.of());
        when(repository.gapsByUser(anyCollection())).thenAnswer(inv -> {
            Map<UUID, List<GapRow>> out = new LinkedHashMap<>();
            for (Object o : (java.util.Collection<?>) inv.getArgument(0)) {
                out.put((UUID) o, List.of(new GapRow((UUID) o, skill, BigDecimal.TEN)));
            }
            return out;
        });
        when(repository.courseNamesByLmsCourseId(anyCollection())).thenReturn(Map.of("L1", "Khoa A"));
    }

    private static List<UUID> ids(int n) {
        List<UUID> list = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            list.add(UUID.randomUUID());
        }
        return list;
    }

    @Test
    void listAllReturnsSameRowsAsListPages() {
        List<UUID> all = ids(7);
        UUID skill = UUID.randomUUID();
        stubDataFor(all, skill);
        when(catalog.catalog()).thenReturn(cat(skill, "Java"));
        when(repository.countUsers(any())).thenReturn(7L);
        when(repository.findUserIds(any(), eq(UpskillingService.MAX_EXPORT_ROWS))).thenReturn(all);
        when(repository.findUserPage(any(), eq(1), eq(3))).thenReturn(new UserPage(all.subList(0, 3), 7));
        when(repository.findUserPage(any(), eq(2), eq(3))).thenReturn(new UserPage(all.subList(3, 6), 7));
        when(repository.findUserPage(any(), eq(3), eq(3))).thenReturn(new UserPage(all.subList(6, 7), 7));

        List<UpskillingRowResponse> paged = new ArrayList<>();
        for (int p = 1; p <= 3; p++) {
            paged.addAll(service.list("Khoa", null, null, null, p, 3).items());
        }
        List<UpskillingRowResponse> exported = service.listAll("Khoa", null, null, null);

        assertThat(exported).hasSize(7).isEqualTo(paged);
    }

    @Test
    void listAllBatchesBy500() {
        List<UUID> all = ids(1200);
        UUID skill = UUID.randomUUID();
        stubDataFor(all, skill);
        when(catalog.catalog()).thenReturn(Map.of());
        when(repository.countUsers(any())).thenReturn(1200L);
        when(repository.findUserIds(any(), anyInt())).thenReturn(all);

        List<UpskillingRowResponse> rows = service.listAll(null, null, null, null);

        assertThat(rows).hasSize(1200);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<java.util.Collection<UUID>> cap = ArgumentCaptor.forClass(java.util.Collection.class);
        verify(repository, Mockito.times(3)).enrollmentsByUser(cap.capture());
        assertThat(cap.getAllValues()).extracting(java.util.Collection::size).containsExactly(500, 500, 200);
    }

    @Test
    void listAllRejectsOver5000Total() {
        when(repository.countUsers(any())).thenReturn(5001L);

        assertThatThrownBy(() -> service.listAll(null, null, null, null))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Có 5001 ứng viên khớp bộ lọc, vượt giới hạn 5000; hãy lọc bớt trước khi xuất");
        verify(repository, never()).findUserIds(any(), anyInt());
        verifyNoInteractions(catalog);
    }

    @Test
    void listAllExactly5000Allowed() {
        List<UUID> all = ids(5000);
        stubDataFor(all, UUID.randomUUID());
        when(catalog.catalog()).thenReturn(Map.of());
        when(repository.countUsers(any())).thenReturn(5000L);
        when(repository.findUserIds(any(), eq(5000))).thenReturn(all);

        assertThat(service.listAll(null, null, null, null)).hasSize(5000);
    }

    @Test
    void listAllEmptySkipsCatalog() {
        when(repository.countUsers(any())).thenReturn(0L);

        assertThat(service.listAll(null, null, null, null)).isEmpty();
        verifyNoInteractions(catalog);
        verify(repository, never()).findUserIds(any(), anyInt());
    }

    @Test
    void listAllValidatesStatusAndSkillId() {
        assertThatThrownBy(() -> service.listAll(null, null, "DONE", null)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.listAll(null, null, null, "khong-phai-uuid"))
                .isInstanceOf(BadRequestException.class);
        verifyNoInteractions(repository);
    }

    @Test
    void listAllCatalogCalledOnce() {
        List<UUID> all = ids(1200);
        stubDataFor(all, UUID.randomUUID());
        when(catalog.catalog()).thenReturn(Map.of());
        when(repository.countUsers(any())).thenReturn(1200L);
        when(repository.findUserIds(any(), anyInt())).thenReturn(all);

        service.listAll(null, null, null, null);

        verify(catalog, Mockito.times(1)).catalog();
    }

    @Test
    void listAllKeepsOrderAcrossBatches() {
        List<UUID> all = ids(1100);
        stubDataFor(all, UUID.randomUUID());
        when(catalog.catalog()).thenReturn(Map.of());
        when(repository.countUsers(any())).thenReturn(1100L);
        when(repository.findUserIds(any(), anyInt())).thenReturn(all);

        List<UpskillingRowResponse> rows = service.listAll(null, null, null, null);

        assertThat(rows).extracting(r -> r.candidate().userId()).containsExactlyElementsOf(all);
    }

    @Test
    void catalogFailurePropagates() {
        onePerson(List.of(), List.of(), null);
        when(catalog.catalog()).thenThrow(new LearningException(LearningErrorCode.EXTERNAL_UNAVAILABLE));

        assertThatThrownBy(() -> service.list(null, null, null, null, 1, 20))
                .isInstanceOf(LearningException.class);
    }
}
