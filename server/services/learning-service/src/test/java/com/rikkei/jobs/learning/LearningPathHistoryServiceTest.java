package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.rikkei.jobs.learning.dto.response.LearningPathHistoryItemResponse;
import com.rikkei.jobs.learning.dto.response.LearningPathHistoryResponse;
import com.rikkei.jobs.learning.entity.LearningPath;
import com.rikkei.jobs.learning.entity.LearningPathStatus;
import com.rikkei.jobs.learning.entity.LearningPathStep;
import com.rikkei.jobs.learning.entity.StepStatus;
import com.rikkei.jobs.learning.entity.TargetPosition;
import com.rikkei.jobs.learning.entity.TargetType;
import com.rikkei.jobs.learning.mapper.CourseSuggestionMapper;
import com.rikkei.jobs.learning.mapper.GapAnalysisMapper;
import com.rikkei.jobs.learning.mapper.LearningPathMapper;
import com.rikkei.jobs.learning.mapper.TargetMapper;
import com.rikkei.jobs.learning.repository.EnrollmentRepository;
import com.rikkei.jobs.learning.repository.LearningPathRepository;
import com.rikkei.jobs.learning.repository.LearningPathStepRepository;
import com.rikkei.jobs.learning.repository.SkillCourseMappingRepository;
import com.rikkei.jobs.learning.repository.TargetPositionRepository;
import com.rikkei.jobs.learning.client.SkillCatalogClient;
import com.rikkei.jobs.learning.service.CourseSuggestionService;
import com.rikkei.jobs.learning.service.EnrollmentRefreshService;
import com.rikkei.jobs.learning.service.GapAnalysisService;
import com.rikkei.jobs.learning.service.LearningPathReconciler;
import com.rikkei.jobs.learning.service.LearningPathWriter;
import com.rikkei.jobs.learning.service.impl.LearningPathServiceImpl;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Kiểm thử {@code LearningPathService.history}: chỉ đọc DB, nạp bước và tên vị trí theo lô. */
class LearningPathHistoryServiceTest {

    LearningPathRepository pathRepository = mock(LearningPathRepository.class);
    LearningPathStepRepository stepRepository = mock(LearningPathStepRepository.class);
    TargetPositionRepository positionRepository = mock(TargetPositionRepository.class);
    LearningPathServiceImpl service;

    final UUID userId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new LearningPathServiceImpl(pathRepository, mock(GapAnalysisService.class),
                mock(CourseSuggestionService.class), mock(EnrollmentRepository.class),
                mock(SkillCourseMappingRepository.class), mock(LearningPathWriter.class),
                new LearningPathMapper(mock(CourseSuggestionMapper.class)), stepRepository,
                mock(EnrollmentRefreshService.class), mock(LearningPathReconciler.class),
                mock(SkillCatalogClient.class), new GapAnalysisMapper(), positionRepository, new TargetMapper());
    }

    private LearningPath path(TargetType type, UUID targetId, Instant archivedAt) {
        LearningPath p = new LearningPath();
        p.setId(UUID.randomUUID());
        p.setUserId(userId);
        p.setTargetType(type);
        p.setTargetId(targetId);
        p.setReadinessAtStart(40);
        p.setStatus(LearningPathStatus.ARCHIVED);
        p.setCreatedAt(archivedAt.minusSeconds(3600));
        p.setArchivedAt(archivedAt);
        return p;
    }

    private LearningPathStep step(UUID pathId, int order, StepStatus status) {
        LearningPathStep s = new LearningPathStep();
        s.setPathId(pathId);
        s.setStepOrder(order);
        s.setSkillId(UUID.randomUUID());
        s.setLmsCourseId("C" + order);
        s.setStatus(status);
        return s;
    }

    private TargetPosition position(UUID id, String name) {
        TargetPosition tp = new TargetPosition();
        tp.setId(id);
        tp.setCode("P");
        tp.setName(name);
        return tp;
    }

    private void stubPaths(LearningPath... paths) {
        when(pathRepository.findTop50ByUserIdAndStatusOrderByArchivedAtDescCreatedAtDesc(
                userId, LearningPathStatus.ARCHIVED)).thenReturn(List.of(paths));
    }

    @Test
    void emptyHistoryReturnsEmptyItems() {
        stubPaths();

        LearningPathHistoryResponse result = service.history(userId);

        assertThat(result.items()).isEmpty();
        verify(stepRepository, never()).findByPathIdIn(any());
        verify(positionRepository, never()).findAllById(any());
    }

    @Test
    void itemsKeepRepositoryOrder() {
        LearningPath newer = path(TargetType.JOB, UUID.randomUUID(), Instant.parse("2026-12-10T00:00:00Z"));
        LearningPath older = path(TargetType.JOB, UUID.randomUUID(), Instant.parse("2026-11-10T00:00:00Z"));
        stubPaths(newer, older);
        when(stepRepository.findByPathIdIn(any())).thenReturn(List.of());

        List<LearningPathHistoryItemResponse> items = service.history(userId).items();

        assertThat(items).extracting(LearningPathHistoryItemResponse::id).containsExactly(newer.getId(), older.getId());
    }

    @Test
    void progressCountsOnlyDoneSteps() {
        LearningPath p = path(TargetType.JOB, UUID.randomUUID(), Instant.parse("2026-12-10T00:00:00Z"));
        stubPaths(p);
        when(stepRepository.findByPathIdIn(any())).thenReturn(List.of(
                step(p.getId(), 1, StepStatus.DONE), step(p.getId(), 2, StepStatus.DONE),
                step(p.getId(), 3, StepStatus.DOING), step(p.getId(), 4, StepStatus.TODO)));

        LearningPathHistoryItemResponse item = service.history(userId).items().get(0);

        assertThat(item.progress().done()).isEqualTo(2);
        assertThat(item.progress().total()).isEqualTo(4);
        assertThat(item.progress().percent()).isEqualTo(50);
    }

    @Test
    void positionNameComesFromTargetPositions() {
        UUID positionId = UUID.randomUUID();
        LearningPath p = path(TargetType.POSITION, positionId, Instant.parse("2026-12-10T00:00:00Z"));
        stubPaths(p);
        when(stepRepository.findByPathIdIn(any())).thenReturn(List.of());
        when(positionRepository.findAllById(any())).thenReturn(List.of(position(positionId, "Java Dev")));

        LearningPathHistoryItemResponse item = service.history(userId).items().get(0);

        assertThat(item.target().type()).isEqualTo(TargetType.POSITION);
        assertThat(item.target().id()).isEqualTo(positionId);
        assertThat(item.target().name()).isEqualTo("Java Dev");
    }

    @Test
    void jobTargetHasNullName() {
        UUID jobId = UUID.randomUUID();
        LearningPath p = path(TargetType.JOB, jobId, Instant.parse("2026-12-10T00:00:00Z"));
        stubPaths(p);
        when(stepRepository.findByPathIdIn(any())).thenReturn(List.of());

        LearningPathHistoryItemResponse item = service.history(userId).items().get(0);

        assertThat(item.target().type()).isEqualTo(TargetType.JOB);
        assertThat(item.target().id()).isEqualTo(jobId);
        assertThat(item.target().name()).isNull();
    }

    @Test
    void loadsStepsInOneCall() {
        LearningPath a = path(TargetType.JOB, UUID.randomUUID(), Instant.parse("2026-12-10T00:00:00Z"));
        LearningPath b = path(TargetType.JOB, UUID.randomUUID(), Instant.parse("2026-11-10T00:00:00Z"));
        stubPaths(a, b);
        when(stepRepository.findByPathIdIn(any())).thenReturn(List.of());

        service.history(userId);

        verify(stepRepository, times(1)).findByPathIdIn(any());
        verify(stepRepository, never()).findByPathIdOrderByStepOrder(any());
    }

    @Test
    void missingPositionKeepsNullName() {
        UUID positionId = UUID.randomUUID();
        LearningPath p = path(TargetType.POSITION, positionId, Instant.parse("2026-12-10T00:00:00Z"));
        stubPaths(p);
        when(stepRepository.findByPathIdIn(any())).thenReturn(List.of());
        when(positionRepository.findAllById(any())).thenReturn(List.of());

        LearningPathHistoryItemResponse item = service.history(userId).items().get(0);

        assertThat(item.target().type()).isEqualTo(TargetType.POSITION);
        assertThat(item.target().id()).isEqualTo(positionId);
        assertThat(item.target().name()).isNull();
    }
}
