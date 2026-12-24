package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.learning.client.CatalogSkill;
import com.rikkei.jobs.learning.client.JobRequirement;
import com.rikkei.jobs.learning.client.JobRequirements;
import com.rikkei.jobs.learning.client.JobSkillClient;
import com.rikkei.jobs.learning.client.ProfileSkillClient;
import com.rikkei.jobs.learning.client.SkillCatalogClient;
import com.rikkei.jobs.learning.entity.CandidateTarget;
import com.rikkei.jobs.learning.entity.GapResult;
import com.rikkei.jobs.learning.entity.TargetType;
import com.rikkei.jobs.learning.exception.LearningErrorCode;
import com.rikkei.jobs.learning.exception.LearningException;
import com.rikkei.jobs.learning.repository.CandidateTargetRepository;
import com.rikkei.jobs.learning.repository.GapResultRepository;
import com.rikkei.jobs.learning.service.GapResultWriter;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Kiểm thử tích hợp cho {@code GET /me/gap-analysis} của learning-service, nghiệm thu bằng các ví dụ số liệu của spec. */
@SpringBootTest(properties = "app.jwt.secret=test_secret_test_secret_test_secret_test_secret")
@ActiveProfiles("h2")
@AutoConfigureMockMvc
class GapAnalysisApiTest {

    private static final UUID POS_JAVA_BACKEND = UUID.fromString("00000000-0000-0000-0004-000000000001");
    private static final UUID POS_FRONTEND_REACT = UUID.fromString("00000000-0000-0000-0004-000000000002");
    private static final UUID JD7 = UUID.fromString("00000000-0000-0000-0003-000000000007");

    private static final UUID JAVA = skill(1);
    private static final UUID SPRING_BOOT = skill(2);
    private static final UUID SQL = skill(3);
    private static final UUID GIT = skill(4);
    private static final UUID OOP = skill(13);

    private static final Map<UUID, String> SKILL_CODES = new LinkedHashMap<>();

    static {
        SKILL_CODES.put(skill(1), "JAVA");
        SKILL_CODES.put(skill(2), "SPRING_BOOT");
        SKILL_CODES.put(skill(3), "SQL");
        SKILL_CODES.put(skill(4), "GIT");
        SKILL_CODES.put(skill(5), "REST_API");
        SKILL_CODES.put(skill(6), "HTML_CSS");
        SKILL_CODES.put(skill(7), "JAVASCRIPT");
        SKILL_CODES.put(skill(8), "CLEAN_CODE");
        SKILL_CODES.put(skill(9), "REACTJS");
        SKILL_CODES.put(skill(11), "DOCKER");
        SKILL_CODES.put(skill(13), "OOP");
        SKILL_CODES.put(skill(15), "TESTING");
        SKILL_CODES.put(skill(19), "TEAMWORK");
    }

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired CandidateTargetRepository candidateTargetRepository;
    @Autowired GapResultRepository gapResultRepository;

    @MockBean JobSkillClient jobSkillClient;
    @MockBean ProfileSkillClient profileSkillClient;
    @MockBean SkillCatalogClient skillCatalogClient;
    @SpyBean GapResultWriter writer;

    private final List<UUID> testUserIds = new ArrayList<>();

    @BeforeEach
    void stubCatalog() {
        when(skillCatalogClient.catalog()).thenReturn(fullCatalog());
    }

    @AfterEach
    void cleanUp() {
        for (UUID id : testUserIds) {
            candidateTargetRepository.findById(id).ifPresent(candidateTargetRepository::delete);
            gapResultRepository.findAll().stream()
                    .filter(row -> id.equals(row.getUserId()))
                    .forEach(gapResultRepository::delete);
        }
    }

    @Test
    void c1JavaBackendReadiness50() throws Exception {
        UUID userId = newCandidateId();
        saveTarget(userId, POS_JAVA_BACKEND, null);
        stubScores(userId, c1());

        callGap(userId, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.target.type").value("POSITION"))
                .andExpect(jsonPath("$.target.id").value(POS_JAVA_BACKEND.toString()))
                .andExpect(jsonPath("$.target.name").value("Java Backend Fresher"))
                .andExpect(jsonPath("$.readiness").value(50))
                .andExpect(jsonPath("$.items.length()").value(4))
                .andExpect(jsonPath("$.items[0].skill.code").value("OOP"))
                .andExpect(jsonPath("$.items[1].skill.code").value("REST_API"))
                .andExpect(jsonPath("$.items[2].skill.code").value("TESTING"))
                .andExpect(jsonPath("$.items[3].skill.code").value("DOCKER"))
                .andExpect(jsonPath("$.items[0].mandatory").value(true))
                .andExpect(jsonPath("$.items[1].mandatory").value(true))
                .andExpect(jsonPath("$.items[0].required").value(60))
                .andExpect(jsonPath("$.items[1].required").value(60))
                .andExpect(jsonPath("$.items[2].required").value(50))
                .andExpect(jsonPath("$.items[3].required").value(40))
                .andExpect(jsonPath("$.items[0].current").value(0))
                .andExpect(jsonPath("$.items[1].current").value(0))
                .andExpect(jsonPath("$.items[2].current").value(0))
                .andExpect(jsonPath("$.items[3].current").value(0))
                .andExpect(jsonPath("$.items[0].gap").value(60))
                .andExpect(jsonPath("$.items[1].gap").value(60))
                .andExpect(jsonPath("$.items[2].gap").value(50))
                .andExpect(jsonPath("$.items[3].gap").value(40))
                .andExpect(jsonPath("$.items[0].priority").value("HIGH"))
                .andExpect(jsonPath("$.items[1].priority").value("HIGH"))
                .andExpect(jsonPath("$.items[2].priority").value("MEDIUM"))
                .andExpect(jsonPath("$.items[3].priority").value("MEDIUM"));

        List<GapResult> rows = snapshot(userId, TargetType.POSITION, POS_JAVA_BACKEND);
        assertThat(rows).hasSize(8);
        assertThat(rows.stream().filter(r -> r.getGap().signum() == 0).count()).isEqualTo(4);
    }

    @Test
    void c3JavaBackendReadiness13() throws Exception {
        UUID userId = newCandidateId();
        saveTarget(userId, POS_JAVA_BACKEND, null);
        stubScores(userId, c3());

        callGap(userId, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.readiness").value(13))
                .andExpect(jsonPath("$.items.length()").value(7))
                .andExpect(jsonPath("$.items[0].skill.code").value("OOP"))
                .andExpect(jsonPath("$.items[1].skill.code").value("REST_API"))
                .andExpect(jsonPath("$.items[2].skill.code").value("GIT"))
                .andExpect(jsonPath("$.items[3].skill.code").value("TESTING"))
                .andExpect(jsonPath("$.items[4].skill.code").value("DOCKER"))
                .andExpect(jsonPath("$.items[5].skill.code").value("JAVA"))
                .andExpect(jsonPath("$.items[5].gap").value(13.89))
                .andExpect(jsonPath("$.items[5].priority").value("MEDIUM"))
                .andExpect(jsonPath("$.items[6].skill.code").value("SQL"))
                .andExpect(jsonPath("$.items[6].gap").value(1.15))
                .andExpect(jsonPath("$.items[6].priority").value("LOW"));
    }

    @Test
    void c3PreviewJd7UsesJdMinScoreAndKeepsSavedTarget() throws Exception {
        UUID userId = newCandidateId();
        saveTarget(userId, POS_JAVA_BACKEND, null);
        // Đọc lại từ DB để so sánh đúng độ chính xác thời gian đã lưu.
        CandidateTarget saved = candidateTargetRepository.findById(userId).orElseThrow();
        stubScores(userId, c3());
        stubJd7(List.of(req(JAVA), req(SQL), req(GIT)));

        callGap(userId, JD7)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.target.type").value("JOB"))
                .andExpect(jsonPath("$.target.id").value(JD7.toString()))
                .andExpect(jsonPath("$.target.name").value("Fresher Java (mẫu DN-06)"))
                .andExpect(jsonPath("$.readiness").value(0))
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[0].skill.code").value("GIT"))
                .andExpect(jsonPath("$.items[0].gap").value(60))
                .andExpect(jsonPath("$.items[0].priority").value("HIGH"))
                .andExpect(jsonPath("$.items[1].skill.code").value("JAVA"))
                .andExpect(jsonPath("$.items[1].gap").value(3.89))
                .andExpect(jsonPath("$.items[1].priority").value("LOW"))
                .andExpect(jsonPath("$.items[2].skill.code").value("SQL"))
                .andExpect(jsonPath("$.items[2].gap").value(1.15))
                .andExpect(jsonPath("$.items[2].priority").value("LOW"));

        CandidateTarget after = candidateTargetRepository.findById(userId).orElseThrow();
        assertThat(after.getPositionId()).isEqualTo(POS_JAVA_BACKEND);
        assertThat(after.getJobId()).isNull();
        assertThat(after.getChosenAt()).isEqualTo(saved.getChosenAt());
        assertThat(snapshot(userId, TargetType.JOB, JD7)).hasSize(3);
    }

    @Test
    void c2Jd7ReadinessHundredEmptyItems() throws Exception {
        UUID userId = newCandidateId();
        stubScores(userId, c2());
        stubJd7(List.of(req(JAVA), req(SQL), req(GIT)));

        callGap(userId, JD7)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.readiness").value(100))
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.items.length()").value(0));

        List<GapResult> rows = snapshot(userId, TargetType.JOB, JD7);
        assertThat(rows).hasSize(3);
        assertThat(rows).allMatch(r -> r.getGap().signum() == 0);
    }

    @Test
    void changingTargetChangesResult() throws Exception {
        UUID userId = newCandidateId();
        saveTarget(userId, POS_JAVA_BACKEND, null);
        stubScores(userId, c1());

        callGap(userId, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.readiness").value(50));

        saveTarget(userId, POS_FRONTEND_REACT, null);

        callGap(userId, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.target.name").value("Frontend ReactJS Fresher"))
                .andExpect(jsonPath("$.readiness").value(14))
                .andExpect(jsonPath("$.items.length()").value(6))
                .andExpect(jsonPath("$.items[0].skill.code").value("HTML_CSS"))
                .andExpect(jsonPath("$.items[0].gap").value(70))
                .andExpect(jsonPath("$.items[0].priority").value("HIGH"))
                .andExpect(jsonPath("$.items[1].skill.code").value("JAVASCRIPT"))
                .andExpect(jsonPath("$.items[1].gap").value(70))
                .andExpect(jsonPath("$.items[1].priority").value("HIGH"))
                .andExpect(jsonPath("$.items[2].skill.code").value("REACTJS"))
                .andExpect(jsonPath("$.items[2].gap").value(65))
                .andExpect(jsonPath("$.items[2].priority").value("HIGH"))
                .andExpect(jsonPath("$.items[3].skill.code").value("CLEAN_CODE"))
                .andExpect(jsonPath("$.items[3].gap").value(50))
                .andExpect(jsonPath("$.items[3].priority").value("HIGH"))
                .andExpect(jsonPath("$.items[4].skill.code").value("REST_API"))
                .andExpect(jsonPath("$.items[4].gap").value(40))
                .andExpect(jsonPath("$.items[4].priority").value("MEDIUM"))
                .andExpect(jsonPath("$.items[5].skill.code").value("TEAMWORK"))
                .andExpect(jsonPath("$.items[5].gap").value(40))
                .andExpect(jsonPath("$.items[5].priority").value("MEDIUM"));
    }

    @Test
    void recomputingKeepsSingleSnapshot() throws Exception {
        UUID userId = newCandidateId();
        saveTarget(userId, POS_JAVA_BACKEND, null);
        stubScores(userId, c1());

        String first = callGap(userId, null).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        int rowsAfterFirst = snapshot(userId, TargetType.POSITION, POS_JAVA_BACKEND).size();
        String second = callGap(userId, null).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertThat(rowsAfterFirst).isEqualTo(8);
        assertThat(snapshot(userId, TargetType.POSITION, POS_JAVA_BACKEND)).hasSize(rowsAfterFirst);
        assertThat(second).isEqualTo(first);
    }

    @Test
    void noSavedTargetAndNoJobIdIs404TargetNotSet() throws Exception {
        UUID userId = newCandidateId();

        callGap(userId, null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TARGET_NOT_SET"));
    }

    @Test
    void previewWithoutSavedTargetWorks() throws Exception {
        UUID userId = newCandidateId();
        stubScores(userId, c2());
        stubJd7(List.of(req(JAVA), req(SQL), req(GIT)));

        callGap(userId, JD7)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.target.type").value("JOB"))
                .andExpect(jsonPath("$.readiness").value(100));

        assertThat(candidateTargetRepository.findById(userId)).isEmpty();
    }

    @Test
    void unknownPreviewJobIs404() throws Exception {
        UUID userId = newCandidateId();
        UUID unknown = UUID.randomUUID();
        when(jobSkillClient.jobRequirements(unknown)).thenThrow(new ResourceNotFoundException("Không tìm thấy JD"));

        callGap(userId, unknown)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void invalidJobIdIs400BadRequest() throws Exception {
        UUID userId = newCandidateId();

        mvc.perform(get("/me/gap-analysis")
                        .param("jobId", "abc")
                        .header("Authorization", "Bearer " + candidateToken(userId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }

    @Test
    void anyClientFailureIs503AndLeavesOldSnapshot() throws Exception {
        for (String failing : List.of("profile", "catalog", "job")) {
            UUID userId = newCandidateId();
            reset(profileSkillClient, skillCatalogClient, jobSkillClient);
            when(skillCatalogClient.catalog()).thenReturn(fullCatalog());
            stubScores(userId, c3());
            stubJd7(List.of(req(JAVA), req(SQL), req(GIT)));

            callGap(userId, JD7).andExpect(status().isOk());
            Map<UUID, Instant> before = computedAtBySkill(userId, TargetType.JOB, JD7);
            assertThat(before).hasSize(3);

            reset(writer);
            LearningException unavailable = new LearningException(
                    LearningErrorCode.EXTERNAL_UNAVAILABLE, LearningErrorCode.EXTERNAL_UNAVAILABLE.defaultMessage());
            switch (failing) {
                case "profile" -> when(profileSkillClient.verifiedScores(any(), any())).thenThrow(unavailable);
                case "catalog" -> when(skillCatalogClient.catalog()).thenThrow(unavailable);
                default -> when(jobSkillClient.jobRequirements(JD7)).thenThrow(unavailable);
            }

            callGap(userId, JD7)
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.code").value("EXTERNAL_UNAVAILABLE"));

            verify(writer, never()).replace(any(), any(), any(), any());
            assertThat(computedAtBySkill(userId, TargetType.JOB, JD7)).isEqualTo(before);
        }
    }

    @Test
    void forwardsAuthorizationAndUsesOnlyVerifiedScores() throws Exception {
        UUID userId = newCandidateId();
        saveTarget(userId, POS_JAVA_BACKEND, null);
        stubScores(userId, c1());
        String token = candidateToken(userId);

        mvc.perform(get("/me/gap-analysis").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        verify(profileSkillClient, times(1)).verifiedScores(userId, "Bearer " + token);
        verifyNoMoreInteractions(profileSkillClient);
    }

    @Test
    void skillMissingFromCatalogFallsBackToSkillId() throws Exception {
        UUID userId = newCandidateId();
        saveTarget(userId, POS_JAVA_BACKEND, null);
        stubScores(userId, c1());
        Map<UUID, CatalogSkill> catalog = fullCatalog();
        catalog.remove(OOP);
        when(skillCatalogClient.catalog()).thenReturn(catalog);

        callGap(userId, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].skill.id").value(OOP.toString()))
                .andExpect(jsonPath("$.items[0].skill.name").value(OOP.toString()))
                .andExpect(jsonPath("$.items[0].skill.code").value(OOP.toString()));
    }

    @Test
    void duplicateSnapshotWriteIsIgnored() throws Exception {
        UUID userId = newCandidateId();
        saveTarget(userId, POS_JAVA_BACKEND, null);
        stubScores(userId, c1());
        doThrow(new DataIntegrityViolationException("dup")).when(writer).replace(any(), any(), any(), any());

        callGap(userId, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.readiness").value(50))
                .andExpect(jsonPath("$.items.length()").value(4));
    }

    @Test
    void concurrentLockOnSnapshotWriteIsIgnored() throws Exception {
        UUID userId = newCandidateId();
        saveTarget(userId, POS_JAVA_BACKEND, null);
        stubScores(userId, c1());
        doThrow(new CannotAcquireLockException("lock")).when(writer).replace(any(), any(), any(), any());

        callGap(userId, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.readiness").value(50))
                .andExpect(jsonPath("$.items.length()").value(4));
    }

    @Test
    void targetWithoutSkillsGivesZeroReadiness() throws Exception {
        UUID userId = newCandidateId();
        stubScores(userId, c1());
        stubJd7(List.of());

        callGap(userId, JD7)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.readiness").value(0))
                .andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void withoutTokenIs401() throws Exception {
        mvc.perform(get("/me/gap-analysis"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void nonCandidateRolesAre403() throws Exception {
        assertForbidden(jwt.generateJwtToken(UUID.randomUUID(), Role.HR, UUID.randomUUID()));
        for (Role role : List.of(Role.MENTOR, Role.STAFF, Role.ADMIN)) {
            assertForbidden(jwt.generateJwtToken(UUID.randomUUID(), role, null));
        }
    }

    private void assertForbidden(String token) throws Exception {
        mvc.perform(get("/me/gap-analysis").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    // ---- Hỗ trợ ----

    private static UUID skill(int n) {
        return UUID.fromString(String.format("00000000-0000-0000-0001-%012d", n));
    }

    private static JobRequirement req(UUID skillId) {
        return new JobRequirement(skillId, true, 60);
    }

    private static Map<UUID, CatalogSkill> fullCatalog() {
        Map<UUID, CatalogSkill> catalog = new HashMap<>();
        SKILL_CODES.forEach((id, code) -> catalog.put(id, new CatalogSkill(id, code, "Tên " + code)));
        return catalog;
    }

    private static Map<UUID, BigDecimal> c1() {
        return Map.of(
                JAVA, new BigDecimal("82.058824"),
                SPRING_BOOT, new BigDecimal("79.545455"),
                SQL, new BigDecimal("81.153846"),
                GIT, new BigDecimal("90"));
    }

    private static Map<UUID, BigDecimal> c2() {
        return Map.of(JAVA, new BigDecimal("65"), SQL, new BigDecimal("65"), GIT, new BigDecimal("80"));
    }

    private static Map<UUID, BigDecimal> c3() {
        return Map.of(
                JAVA, new BigDecimal("56.111111"),
                SPRING_BOOT, new BigDecimal("72"),
                SQL, new BigDecimal("58.846154"));
    }

    private void stubScores(UUID userId, Map<UUID, BigDecimal> scores) {
        when(profileSkillClient.verifiedScores(any(), any())).thenReturn(scores);
    }

    private void stubJd7(List<JobRequirement> skills) {
        when(jobSkillClient.jobRequirements(JD7))
                .thenReturn(new JobRequirements(JD7, "Fresher Java (mẫu DN-06)", skills));
    }

    private CandidateTarget saveTarget(UUID userId, UUID positionId, UUID jobId) {
        CandidateTarget target = candidateTargetRepository.findById(userId).orElseGet(() -> {
            CandidateTarget created = new CandidateTarget();
            created.setUserId(userId);
            return created;
        });
        target.setPositionId(positionId);
        target.setJobId(jobId);
        target.setChosenAt(Instant.now());
        return candidateTargetRepository.save(target);
    }

    private List<GapResult> snapshot(UUID userId, TargetType type, UUID targetId) {
        return gapResultRepository.findByUserIdAndTargetTypeAndTargetId(userId, type, targetId);
    }

    private Map<UUID, Instant> computedAtBySkill(UUID userId, TargetType type, UUID targetId) {
        Map<UUID, Instant> map = new HashMap<>();
        snapshot(userId, type, targetId).forEach(r -> map.put(r.getSkillId(), r.getComputedAt()));
        return map;
    }

    private ResultActions callGap(UUID userId, UUID jobId) throws Exception {
        var request = get("/me/gap-analysis").header("Authorization", "Bearer " + candidateToken(userId));
        if (jobId != null) {
            request = request.param("jobId", jobId.toString());
        }
        return mvc.perform(request);
    }

    private UUID newCandidateId() {
        UUID id = UUID.randomUUID();
        testUserIds.add(id);
        return id;
    }

    private String candidateToken(UUID userId) {
        return jwt.generateJwtToken(userId, Role.CANDIDATE, null);
    }
}
