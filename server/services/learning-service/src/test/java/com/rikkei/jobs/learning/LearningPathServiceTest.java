package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;

import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.learning.client.CatalogSkill;
import com.rikkei.jobs.learning.client.SkillCatalogClient;
import com.rikkei.jobs.learning.dto.response.GapDetail;
import com.rikkei.jobs.learning.dto.response.RadarSkillResponse;
import com.rikkei.jobs.learning.entity.LearningPathStep;
import com.rikkei.jobs.learning.entity.StepStatus;
import com.rikkei.jobs.learning.mapper.GapAnalysisMapper;
import com.rikkei.jobs.learning.mapper.TargetMapper;
import com.rikkei.jobs.learning.repository.LearningPathStepRepository;
import com.rikkei.jobs.learning.service.EnrollmentRefreshService;
import com.rikkei.jobs.learning.service.LearningPathReconciler;
import com.rikkei.jobs.learning.dto.response.UncoveredReason;
import java.util.Optional;
import org.mockito.InOrder;
import com.rikkei.jobs.learning.dto.response.CourseOptionResponse;
import com.rikkei.jobs.learning.dto.response.CourseSuggestionItemResponse;
import com.rikkei.jobs.learning.dto.response.CourseSuggestionResponse;
import com.rikkei.jobs.learning.dto.response.GapAnalysisResponse;
import com.rikkei.jobs.learning.dto.response.GapItemResponse;
import com.rikkei.jobs.learning.dto.response.LearningPathResponse;
import com.rikkei.jobs.learning.dto.response.SkillRefResponse;
import com.rikkei.jobs.learning.dto.response.TargetResponse;
import com.rikkei.jobs.learning.entity.LearningPath;
import com.rikkei.jobs.learning.entity.LearningPathStatus;
import com.rikkei.jobs.learning.entity.SkillLevel;
import com.rikkei.jobs.learning.entity.TargetType;
import com.rikkei.jobs.learning.exception.LearningErrorCode;
import com.rikkei.jobs.learning.exception.LearningException;
import com.rikkei.jobs.learning.mapper.LearningPathMapper;
import com.rikkei.jobs.learning.repository.EnrollmentRepository;
import com.rikkei.jobs.learning.repository.LearningPathRepository;
import com.rikkei.jobs.learning.repository.SkillCourseMappingRepository;
import com.rikkei.jobs.learning.service.CourseSuggestionService;
import com.rikkei.jobs.learning.service.GapAnalysisService;
import com.rikkei.jobs.learning.service.LearningPathWriter;
import com.rikkei.jobs.learning.service.impl.LearningPathServiceImpl;
import com.rikkei.jobs.learning.util.GapPriority;
import com.rikkei.jobs.learning.util.PathPlanner;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

@ExtendWith(MockitoExtension.class)
class LearningPathServiceTest {

    private static final String AUTH = "Bearer x";

    @Mock LearningPathRepository learningPathRepository;
    @Mock GapAnalysisService gapAnalysisService;
    @Mock CourseSuggestionService courseSuggestionService;
    @Mock EnrollmentRepository enrollmentRepository;
    @Mock SkillCourseMappingRepository skillCourseMappingRepository;
    @Mock LearningPathWriter writer;
    @Mock LearningPathMapper mapper;
    @Mock LearningPathStepRepository stepRepository;
    @Mock EnrollmentRefreshService refreshService;
    @Mock LearningPathReconciler reconciler;
    @Mock SkillCatalogClient catalogClient;
    @Mock com.rikkei.jobs.learning.repository.TargetPositionRepository targetPositionRepository;

    LearningPathServiceImpl service;

    final UUID userId = UUID.randomUUID();
    final TargetResponse target = new TargetResponse(TargetType.POSITION, UUID.randomUUID(), "Java Dev");

    @BeforeEach
    void setUp() {
        service = new LearningPathServiceImpl(learningPathRepository, gapAnalysisService, courseSuggestionService,
                enrollmentRepository, skillCourseMappingRepository, writer, mapper, stepRepository, refreshService,
                reconciler, catalogClient, new GapAnalysisMapper(), targetPositionRepository, new TargetMapper());
        lenient().when(learningPathRepository.existsByUserIdAndStatus(userId, LearningPathStatus.ACTIVE))
                .thenReturn(false);
        lenient().when(enrollmentRepository.findByUserIdOrderByEnrolledAtDesc(userId)).thenReturn(List.of());
        lenient().when(skillCourseMappingRepository.findBySkillIdIn(any())).thenReturn(List.of());
    }

    private static GapItemResponse gapItem(UUID id, String code, boolean mandatory, String gap) {
        return new GapItemResponse(new SkillRefResponse(id, code, code), mandatory, 3, BigDecimal.ONE,
                new BigDecimal(gap), GapPriority.HIGH);
    }

    private static CourseSuggestionItemResponse suggestion(GapItemResponse g, String... courseIds) {
        List<CourseOptionResponse> opts = java.util.Arrays.stream(courseIds)
                .map(c -> new CourseOptionResponse(c, c, null, SkillLevel.BASIC, SkillLevel.GOOD, null))
                .toList();
        return new CourseSuggestionItemResponse(g.skill(), g.current(), g.required(), g.gap(), SkillLevel.BASIC, opts);
    }

    private LearningPath activeWithSteps(StepStatus... statuses) {
        LearningPath path = new LearningPath();
        path.setId(UUID.randomUUID());
        when(learningPathRepository.findByUserIdAndStatus(userId, LearningPathStatus.ACTIVE))
                .thenReturn(Optional.of(path));
        List<LearningPathStep> list = new java.util.ArrayList<>();
        for (StepStatus st : statuses) {
            LearningPathStep s = new LearningPathStep();
            s.setPathId(path.getId());
            s.setStatus(st);
            list.add(s);
        }
        when(stepRepository.findByPathIdOrderByStepOrder(path.getId())).thenReturn(list);
        return path;
    }

    @Test
    void activePathShortCircuitsBeforeAnalyze() {
        activeWithSteps(StepStatus.DONE, StepStatus.DOING);

        assertThatThrownBy(() -> service.create(userId, AUTH))
                .isInstanceOfSatisfying(LearningException.class,
                        e -> assertThat(e.getCode()).isEqualTo(LearningErrorCode.LEARNING_PATH_ACTIVE));
        verifyNoInteractions(gapAnalysisService);
        verifyNoInteractions(writer);
    }

    @Test
    void createWithIncompleteActivePathIs409WithoutAnalyzing() {
        activeWithSteps(StepStatus.TODO);

        assertThatThrownBy(() -> service.create(userId, AUTH))
                .isInstanceOfSatisfying(LearningException.class,
                        e -> assertThat(e.getCode()).isEqualTo(LearningErrorCode.LEARNING_PATH_ACTIVE));
        verify(reconciler).reconcile(userId);
        verifyNoInteractions(gapAnalysisService, courseSuggestionService, writer);
    }

    @Test
    void createCallsReconcileFirst() {
        GapAnalysisResponse gap = new GapAnalysisResponse(target, 100, List.of());
        when(gapAnalysisService.analyze(userId, AUTH, null)).thenReturn(gap);

        assertThatThrownBy(() -> service.create(userId, AUTH)).isInstanceOf(LearningException.class);

        InOrder order = inOrder(reconciler, learningPathRepository, gapAnalysisService);
        order.verify(reconciler).reconcile(userId);
        order.verify(learningPathRepository).findByUserIdAndStatus(userId, LearningPathStatus.ACTIVE);
        order.verify(gapAnalysisService).analyze(userId, AUTH, null);
    }

    @Test
    void createWithCompletedActivePathProceeds() {
        activeWithSteps(StepStatus.DONE, StepStatus.DONE);
        GapItemResponse g = gapItem(UUID.randomUUID(), "JAVA", true, "30");
        GapAnalysisResponse gap = new GapAnalysisResponse(target, 40, List.of(g));
        when(gapAnalysisService.analyze(userId, AUTH, null)).thenReturn(gap);
        when(courseSuggestionService.suggestionsFor(userId, gap))
                .thenReturn(new CourseSuggestionResponse(target, List.of(suggestion(g, "C1"))));
        LearningPathResponse response = mock(LearningPathResponse.class);
        when(writer.create(eq(userId), any(), any(), anyInt(), anyList(), anyMap(), any()))
                .thenReturn(new LearningPathWriter.CreatedPath(new LearningPath(), List.of()));
        when(mapper.toResponse(any(), any(), any(), any(), any(), any(), any(), any())).thenReturn(response);

        assertThat(service.create(userId, AUTH)).isSameAs(response);
        verify(writer).create(eq(userId), any(), any(), anyInt(), anyList(), anyMap(), any());
    }

    @Test
    void emptyGapItemsThrowsNoLearningStepsAndNeverWrites() {
        when(gapAnalysisService.analyze(userId, AUTH, null))
                .thenReturn(new GapAnalysisResponse(target, 100, List.of()));

        assertThatThrownBy(() -> service.create(userId, AUTH))
                .isInstanceOfSatisfying(LearningException.class,
                        e -> assertThat(e.getCode()).isEqualTo(LearningErrorCode.NO_LEARNING_STEPS));
        verifyNoInteractions(writer);
    }

    @Test
    void noCourseMatchedThrowsNoLearningStepsAndNeverWrites() {
        GapItemResponse g = gapItem(UUID.randomUUID(), "JAVA", true, "30");
        GapAnalysisResponse gap = new GapAnalysisResponse(target, 40, List.of(g));
        when(gapAnalysisService.analyze(userId, AUTH, null)).thenReturn(gap);
        when(courseSuggestionService.suggestionsFor(userId, gap))
                .thenReturn(new CourseSuggestionResponse(target, List.of(suggestion(g))));

        assertThatThrownBy(() -> service.create(userId, AUTH))
                .isInstanceOfSatisfying(LearningException.class,
                        e -> assertThat(e.getCode()).isEqualTo(LearningErrorCode.NO_LEARNING_STEPS));
        verifyNoInteractions(writer);
    }

    @Test
    void analyzeErrorPropagatesAndNeverWrites() {
        LearningException boom = new LearningException(LearningErrorCode.LEARNING_PATH_ACTIVE, "boom");
        when(gapAnalysisService.analyze(userId, AUTH, null)).thenThrow(boom);

        assertThatThrownBy(() -> service.create(userId, AUTH)).isSameAs(boom);
        verifyNoInteractions(writer);
        verifyNoInteractions(courseSuggestionService);
    }

    @Test
    void writerConstraintViolationBecomesLearningPathActive() {
        GapItemResponse g = gapItem(UUID.randomUUID(), "JAVA", true, "30");
        GapAnalysisResponse gap = new GapAnalysisResponse(target, 40, List.of(g));
        when(gapAnalysisService.analyze(userId, AUTH, null)).thenReturn(gap);
        when(courseSuggestionService.suggestionsFor(userId, gap))
                .thenReturn(new CourseSuggestionResponse(target, List.of(suggestion(g, "C1"))));
        when(writer.create(eq(userId), any(), any(), anyInt(), anyList(), anyMap(), any()))
                .thenThrow(new DataIntegrityViolationException("dup"));

        assertThatThrownBy(() -> service.create(userId, AUTH))
                .isInstanceOfSatisfying(LearningException.class,
                        e -> assertThat(e.getCode()).isEqualTo(LearningErrorCode.LEARNING_PATH_ACTIVE));
        verify(mapper, never()).toResponse(any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void passesPlannedStepsInRuleOrder() {
        UUID optional = UUID.randomUUID();
        UUID mandatorySmall = UUID.randomUUID();
        UUID mandatoryBig = UUID.randomUUID();
        GapItemResponse gOpt = gapItem(optional, "AAA", false, "90");
        GapItemResponse gSmall = gapItem(mandatorySmall, "BBB", true, "10");
        GapItemResponse gBig = gapItem(mandatoryBig, "CCC", true, "50");
        GapAnalysisResponse gap = new GapAnalysisResponse(target, 40, List.of(gOpt, gSmall, gBig));
        when(gapAnalysisService.analyze(userId, AUTH, null)).thenReturn(gap);
        when(courseSuggestionService.suggestionsFor(userId, gap)).thenReturn(new CourseSuggestionResponse(target,
                List.of(suggestion(gOpt, "C-OPT"), suggestion(gSmall, "C-SMALL"), suggestion(gBig, "C-BIG"))));
        LearningPath path = new LearningPath();
        LearningPathResponse response = mock(LearningPathResponse.class);
        when(writer.create(eq(userId), any(), any(), anyInt(), anyList(), anyMap(), any()))
                .thenReturn(new LearningPathWriter.CreatedPath(path, List.of()));
        when(mapper.toResponse(any(), any(), any(), any(), any(), any(), any(), any())).thenReturn(response);

        LearningPathResponse result = service.create(userId, AUTH);

        assertThat(result).isSameAs(response);
        ArgumentCaptor<List<PathPlanner.PlannedStep>> steps = ArgumentCaptor.forClass(List.class);
        verify(writer).create(eq(userId), eq(TargetType.POSITION), eq(target.id()), eq(40), steps.capture(), anyMap(), any());
        assertThat(steps.getValue()).extracting(PathPlanner.PlannedStep::lmsCourseId)
                .containsExactly("C-BIG", "C-SMALL", "C-OPT");
        assertThat(steps.getValue()).extracting(PathPlanner.PlannedStep::order).containsExactly(1, 2, 3);
    }

    // ---- get ----

    private LearningPath activePath() {
        LearningPath path = new LearningPath();
        path.setId(UUID.randomUUID());
        path.setTargetType(TargetType.POSITION);
        path.setTargetId(target.id());
        when(learningPathRepository.findByUserIdAndStatus(userId, LearningPathStatus.ACTIVE))
                .thenReturn(Optional.of(path));
        return path;
    }

    private LearningPathStep step(LearningPath path, UUID skillId, String courseId) {
        LearningPathStep step = new LearningPathStep();
        step.setPathId(path.getId());
        step.setStepOrder(1);
        step.setSkillId(skillId);
        step.setLmsCourseId(courseId);
        return step;
    }

    @Test
    void getThrowsNotFoundWithoutCallingLmsWhenNoActivePath() {
        when(learningPathRepository.findByUserIdAndStatus(userId, LearningPathStatus.ACTIVE))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(userId, AUTH))
                .isInstanceOfSatisfying(LearningException.class,
                        e -> assertThat(e.getCode()).isEqualTo(LearningErrorCode.LEARNING_PATH_NOT_FOUND));
        // reconcile chạy trước khi tra cứu (để lộ trình lệch mục tiêu trả 404); chưa đồng bộ, chưa gọi phân tích.
        verifyNoInteractions(refreshService, gapAnalysisService, catalogClient);
    }

    @Test
    void getReconcilesBeforeLookingUpActivePath() {
        LearningPath path = activePath();
        when(stepRepository.findByPathIdOrderByStepOrder(path.getId())).thenReturn(List.of());
        when(gapAnalysisService.analyzeDetailed(userId, AUTH)).thenReturn(
                new GapDetail(new GapAnalysisResponse(target, 70, List.of()), List.of(), Map.of()));

        service.get(userId, AUTH);

        InOrder order = inOrder(reconciler, learningPathRepository);
        order.verify(reconciler).reconcile(userId);
        order.verify(learningPathRepository).findByUserIdAndStatus(userId, LearningPathStatus.ACTIVE);
    }

    @Test
    void getSyncsThenReconcilesInOrder() {
        LearningPath path = activePath();
        when(stepRepository.findByPathIdOrderByStepOrder(path.getId())).thenReturn(List.of());
        GapAnalysisResponse analysis = new GapAnalysisResponse(target, 70, List.of());
        when(gapAnalysisService.analyzeDetailed(userId, AUTH))
                .thenReturn(new GapDetail(analysis, List.of(), Map.of()));

        service.get(userId, AUTH);

        InOrder order = inOrder(refreshService, reconciler, stepRepository, gapAnalysisService);
        order.verify(reconciler).reconcile(userId);
        order.verify(refreshService).sync(userId);
        order.verify(reconciler).reconcile(userId);
        order.verify(stepRepository).findByPathIdOrderByStepOrder(path.getId());
        order.verify(gapAnalysisService).analyzeDetailed(userId, AUTH);
        verify(mapper).toDetailResponse(eq(path), anyList(), eq(target), eq(70), anyMap(), anyList(), anyMap(),
                anyList(), any(), eq(true));
    }

    @Test
    void syncFailureSetsSyncedFalseButStillReturns() {
        for (RuntimeException ex : List.of(new LearningException(LearningErrorCode.EXTERNAL_UNAVAILABLE),
                new ResourceNotFoundException("x"), new IllegalStateException("boom"))) {
            org.mockito.Mockito.reset(refreshService, reconciler, mapper);
            LearningPath path = activePath();
            when(stepRepository.findByPathIdOrderByStepOrder(path.getId())).thenReturn(List.of());
            when(gapAnalysisService.analyzeDetailed(userId, AUTH)).thenReturn(
                    new GapDetail(new GapAnalysisResponse(target, 70, List.of()), List.of(), Map.of()));
            doThrow(ex).when(refreshService).sync(userId);

            service.get(userId, AUTH);

            verify(reconciler, org.mockito.Mockito.times(2)).reconcile(userId);
            verify(mapper).toDetailResponse(any(), anyList(), any(), any(), anyMap(), anyList(), anyMap(),
                    anyList(), any(), eq(false));
        }
    }

    @Test
    void profileFailureNullsCurrentAndRadarKeepsSteps() {
        LearningPath path = activePath();
        LearningPathStep s = step(path, UUID.randomUUID(), "C1");
        when(stepRepository.findByPathIdOrderByStepOrder(path.getId())).thenReturn(List.of(s));
        when(gapAnalysisService.analyzeDetailed(userId, AUTH))
                .thenThrow(new LearningException(LearningErrorCode.EXTERNAL_UNAVAILABLE));
        when(catalogClient.catalog()).thenReturn(Map.of());

        service.get(userId, AUTH);

        verify(mapper).toDetailResponse(eq(path), eq(List.of(s)), any(), isNull(), anyMap(), anyList(), anyMap(),
                eq(List.of()), isNull(), eq(true));
    }

    @Test
    void targetFallsBackToPathTargetWhenProfileDown() {
        LearningPath path = activePath();
        when(stepRepository.findByPathIdOrderByStepOrder(path.getId())).thenReturn(List.of());
        when(gapAnalysisService.analyzeDetailed(userId, AUTH)).thenThrow(new ResourceNotFoundException("x"));
        when(catalogClient.catalog()).thenThrow(new LearningException(LearningErrorCode.EXTERNAL_UNAVAILABLE));

        service.get(userId, AUTH);

        ArgumentCaptor<TargetResponse> captor = ArgumentCaptor.forClass(TargetResponse.class);
        verify(mapper).toDetailResponse(any(), anyList(), captor.capture(), any(), anyMap(), anyList(), anyMap(),
                anyList(), any(), any());
        assertThat(captor.getValue()).isEqualTo(new TargetResponse(TargetType.POSITION, target.id(), null));
    }

    @Test
    @SuppressWarnings("unchecked")
    void catalogFallbackUsedWhenProfileDown() {
        LearningPath path = activePath();
        UUID skillId = UUID.randomUUID();
        when(stepRepository.findByPathIdOrderByStepOrder(path.getId()))
                .thenReturn(List.of(step(path, skillId, "C1")));
        when(gapAnalysisService.analyzeDetailed(userId, AUTH))
                .thenThrow(new LearningException(LearningErrorCode.EXTERNAL_UNAVAILABLE));
        when(catalogClient.catalog()).thenReturn(Map.of(skillId, new CatalogSkill(skillId, "JAVA", "Java")));

        service.get(userId, AUTH);

        ArgumentCaptor<Map<UUID, SkillRefResponse>> captor = ArgumentCaptor.forClass(Map.class);
        verify(mapper).toDetailResponse(any(), anyList(), any(), any(), captor.capture(), anyList(), anyMap(),
                anyList(), any(), any());
        assertThat(captor.getValue().get(skillId).code()).isEqualTo("JAVA");
        assertThat(captor.getValue().get(skillId).name()).isEqualTo("Java");
    }

    @Test
    @SuppressWarnings("unchecked")
    void uncoveredComesFromMissingItemsWithoutStep() {
        LearningPath path = activePath();
        UUID covered = UUID.randomUUID();
        UUID missingId = UUID.randomUUID();
        when(stepRepository.findByPathIdOrderByStepOrder(path.getId()))
                .thenReturn(List.of(step(path, covered, "C1")));
        GapAnalysisResponse analysis = new GapAnalysisResponse(target, 55,
                List.of(gapItem(covered, "JAVA", true, "30"), gapItem(missingId, "SQL", true, "20")));
        when(gapAnalysisService.analyzeDetailed(userId, AUTH))
                .thenReturn(new GapDetail(analysis, List.of(), Map.of()));

        service.get(userId, AUTH);

        ArgumentCaptor<List<PathPlanner.UncoveredSkill>> captor = ArgumentCaptor.forClass(List.class);
        verify(mapper).toDetailResponse(any(), anyList(), any(), eq(55), anyMap(), anyList(), anyMap(),
                captor.capture(), any(), any());
        assertThat(captor.getValue()).containsExactly(
                new PathPlanner.UncoveredSkill(missingId, UncoveredReason.NO_COURSE));
    }
}
