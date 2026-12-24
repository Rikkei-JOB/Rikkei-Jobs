package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.learning.client.JobRequirements;
import com.rikkei.jobs.learning.client.JobSkillClient;
import com.rikkei.jobs.learning.entity.CandidateTarget;
import com.rikkei.jobs.learning.exception.LearningErrorCode;
import com.rikkei.jobs.learning.exception.LearningException;
import com.rikkei.jobs.learning.entity.TargetType;
import com.rikkei.jobs.learning.repository.CandidateTargetRepository;
import com.rikkei.jobs.learning.service.LearningPathReconciler;
import com.rikkei.jobs.learning.service.LearningPathWriter;
import com.rikkei.jobs.learning.util.PathPlanner.PlannedStep;
import java.util.Map;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/** Kiểm thử tích hợp cho hai endpoint {@code PUT /me/target} và {@code GET /me/target} của learning-service. */
@SpringBootTest(properties = "app.jwt.secret=test_secret_test_secret_test_secret_test_secret")
@ActiveProfiles("h2")
@AutoConfigureMockMvc
class CandidateTargetApiTest {

    private static final UUID POS_JAVA_BACKEND = UUID.fromString("00000000-0000-0000-0004-000000000001");
    private static final UUID POS_FRONTEND_REACT = UUID.fromString("00000000-0000-0000-0004-000000000002");

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired CandidateTargetRepository candidateTargetRepository;

    @Autowired LearningPathWriter writer;
    @Autowired JdbcTemplate jdbc;

    @MockBean JobSkillClient jobSkillClient;
    // Bản theo dõi: chạy thật ở các ca lưu trữ, chỉ bị ép ném lỗi ở ca reconcileFailureDoesNotBreakSetTarget.
    @SpyBean LearningPathReconciler reconciler;

    private final List<UUID> testUserIds = new ArrayList<>();

    @AfterEach
    void cleanUpCandidateTargets() {
        for (UUID id : testUserIds) {
            jdbc.update("DELETE FROM learning.learning_path_steps WHERE path_id IN "
                    + "(SELECT id FROM learning.learning_paths WHERE user_id = ?)", id);
            jdbc.update("DELETE FROM learning.learning_paths WHERE user_id = ?", id);
            candidateTargetRepository.findById(id).ifPresent(candidateTargetRepository::delete);
        }
    }

    @Test
    void getBeforeAnyChoiceIs404TargetNotSet() throws Exception {
        String token = candidateToken(newCandidateId());

        mvc.perform(get("/me/target").header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TARGET_NOT_SET"))
                .andExpect(jsonPath("$.message").isNotEmpty());
    }

    @Test
    void putPositionThenGetReturnsPosition() throws Exception {
        String token = candidateToken(newCandidateId());

        mvc.perform(put("/me/target")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"positionId\":\"" + POS_JAVA_BACKEND + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("POSITION"))
                .andExpect(jsonPath("$.id").value(POS_JAVA_BACKEND.toString()))
                .andExpect(jsonPath("$.name").value("Java Backend Fresher"));

        mvc.perform(get("/me/target").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("POSITION"))
                .andExpect(jsonPath("$.id").value(POS_JAVA_BACKEND.toString()))
                .andExpect(jsonPath("$.name").value("Java Backend Fresher"));

        verifyNoInteractions(jobSkillClient);
    }

    @Test
    void putJobValidatesJobThenStoresIt() throws Exception {
        UUID userId = newCandidateId();
        String token = candidateToken(userId);
        UUID jobId = UUID.randomUUID();
        when(jobSkillClient.jobRequirements(jobId))
                .thenReturn(new JobRequirements(jobId, "Backend Java Intern", List.of()));

        mvc.perform(put("/me/target")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jobId\":\"" + jobId + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("JOB"))
                .andExpect(jsonPath("$.id").value(jobId.toString()))
                .andExpect(jsonPath("$.name").value("Backend Java Intern"));

        mvc.perform(get("/me/target").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("JOB"))
                .andExpect(jsonPath("$.id").value(jobId.toString()))
                .andExpect(jsonPath("$.name").value("Backend Java Intern"));

        CandidateTarget saved = requireSingleTargetRow(userId);
        assertThat(saved.getPositionId()).isNull();
        assertThat(saved.getJobId()).isEqualTo(jobId);
        assertThat(saved.getChosenAt()).isNotNull();
    }

    @Test
    void switchingBetweenPositionAndJobKeepsSingleRow() throws Exception {
        UUID userId = newCandidateId();
        String token = candidateToken(userId);
        UUID jobId = UUID.randomUUID();
        when(jobSkillClient.jobRequirements(jobId))
                .thenReturn(new JobRequirements(jobId, "Backend Java Intern", List.of()));

        mvc.perform(put("/me/target")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"positionId\":\"" + POS_JAVA_BACKEND + "\"}"))
                .andExpect(status().isOk());
        CandidateTarget first = requireSingleTargetRow(userId);
        assertThat(first.getPositionId()).isEqualTo(POS_JAVA_BACKEND);
        assertThat(first.getJobId()).isNull();

        mvc.perform(put("/me/target")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jobId\":\"" + jobId + "\"}"))
                .andExpect(status().isOk());
        CandidateTarget second = requireSingleTargetRow(userId);
        assertThat(second.getPositionId()).isNull();
        assertThat(second.getJobId()).isEqualTo(jobId);

        mvc.perform(put("/me/target")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"positionId\":\"" + POS_FRONTEND_REACT + "\"}"))
                .andExpect(status().isOk());
        CandidateTarget third = requireSingleTargetRow(userId);
        assertThat(third.getPositionId()).isEqualTo(POS_FRONTEND_REACT);
        assertThat(third.getJobId()).isNull();

        mvc.perform(get("/me/target").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("POSITION"))
                .andExpect(jsonPath("$.id").value(POS_FRONTEND_REACT.toString()))
                .andExpect(jsonPath("$.name").value("Frontend ReactJS Fresher"));
    }

    @Test
    void bothFieldsOrNoneIs400ValidationError() throws Exception {
        UUID userId = newCandidateId();
        String token = candidateToken(userId);
        UUID jobId = UUID.randomUUID();

        mvc.perform(put("/me/target")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.exactlyOneTarget").isNotEmpty());

        mvc.perform(put("/me/target")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"positionId\":\"" + POS_JAVA_BACKEND + "\",\"jobId\":\"" + jobId + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.exactlyOneTarget").isNotEmpty());

        assertThat(candidateTargetRepository.findById(userId)).isEmpty();
        verifyNoInteractions(jobSkillClient);
    }

    @Test
    void invalidUuidIs400BadRequest() throws Exception {
        UUID userId = newCandidateId();
        String token = candidateToken(userId);

        mvc.perform(put("/me/target")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"positionId\":\"khong-phai-uuid\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        assertThat(candidateTargetRepository.findById(userId)).isEmpty();
    }

    @Test
    void unknownPositionIs404() throws Exception {
        UUID userId = newCandidateId();
        String token = candidateToken(userId);
        UUID unknownPositionId = UUID.fromString("00000000-0000-0000-0004-000000000099");

        mvc.perform(put("/me/target")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"positionId\":\"" + unknownPositionId + "\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        assertThat(candidateTargetRepository.findById(userId)).isEmpty();
    }

    @Test
    void unknownJobIs404() throws Exception {
        UUID unknownJobId = UUID.randomUUID();
        when(jobSkillClient.jobRequirements(unknownJobId))
                .thenThrow(new ResourceNotFoundException("Không tìm thấy JD"));

        UUID freshUserId = newCandidateId();
        mvc.perform(put("/me/target")
                        .header("Authorization", "Bearer " + candidateToken(freshUserId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jobId\":\"" + unknownJobId + "\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        assertThat(candidateTargetRepository.findById(freshUserId)).isEmpty();

        UUID existingUserId = newCandidateId();
        String existingToken = candidateToken(existingUserId);
        mvc.perform(put("/me/target")
                        .header("Authorization", "Bearer " + existingToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"positionId\":\"" + POS_JAVA_BACKEND + "\"}"))
                .andExpect(status().isOk());

        mvc.perform(put("/me/target")
                        .header("Authorization", "Bearer " + existingToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jobId\":\"" + unknownJobId + "\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        CandidateTarget kept = requireSingleTargetRow(existingUserId);
        assertThat(kept.getPositionId()).isEqualTo(POS_JAVA_BACKEND);
        assertThat(kept.getJobId()).isNull();

        mvc.perform(get("/me/target").header("Authorization", "Bearer " + existingToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("POSITION"))
                .andExpect(jsonPath("$.id").value(POS_JAVA_BACKEND.toString()))
                .andExpect(jsonPath("$.name").value("Java Backend Fresher"));
    }

    @Test
    void jobClientUnavailableIs503AndKeepsPreviousTarget() throws Exception {
        UUID userId = newCandidateId();
        String token = candidateToken(userId);
        UUID jobId = UUID.randomUUID();

        mvc.perform(put("/me/target")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"positionId\":\"" + POS_JAVA_BACKEND + "\"}"))
                .andExpect(status().isOk());

        when(jobSkillClient.jobRequirements(jobId))
                .thenThrow(new LearningException(
                        LearningErrorCode.EXTERNAL_UNAVAILABLE,
                        LearningErrorCode.EXTERNAL_UNAVAILABLE.defaultMessage()));

        mvc.perform(put("/me/target")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jobId\":\"" + jobId + "\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("EXTERNAL_UNAVAILABLE"));

        mvc.perform(get("/me/target").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("POSITION"))
                .andExpect(jsonPath("$.id").value(POS_JAVA_BACKEND.toString()))
                .andExpect(jsonPath("$.name").value("Java Backend Fresher"));
    }

    @Test
    void getJobTargetWhenJobNoLongerAvailableReturnsNullName() throws Exception {
        UUID userId = newCandidateId();
        String token = candidateToken(userId);
        UUID jobId = UUID.randomUUID();

        when(jobSkillClient.jobRequirements(jobId))
                .thenReturn(new JobRequirements(jobId, "Backend Java Intern", List.of()))
                .thenThrow(new ResourceNotFoundException("Không tìm thấy JD"));

        mvc.perform(put("/me/target")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jobId\":\"" + jobId + "\"}"))
                .andExpect(status().isOk());

        mvc.perform(get("/me/target").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("JOB"))
                .andExpect(jsonPath("$.id").value(jobId.toString()))
                .andExpect(jsonPath("$.name").value(nullValue()));

        CandidateTarget stillStored = requireSingleTargetRow(userId);
        assertThat(stillStored.getJobId()).isEqualTo(jobId);
        assertThat(stillStored.getPositionId()).isNull();
    }

    @Test
    void getJobTargetWhenCompanyDownIs503() throws Exception {
        UUID userId = newCandidateId();
        String token = candidateToken(userId);
        UUID jobId = UUID.randomUUID();

        when(jobSkillClient.jobRequirements(jobId))
                .thenReturn(new JobRequirements(jobId, "Backend Java Intern", List.of()))
                .thenThrow(new LearningException(
                        LearningErrorCode.EXTERNAL_UNAVAILABLE,
                        LearningErrorCode.EXTERNAL_UNAVAILABLE.defaultMessage()));

        mvc.perform(put("/me/target")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jobId\":\"" + jobId + "\"}"))
                .andExpect(status().isOk());

        mvc.perform(get("/me/target").header("Authorization", "Bearer " + token))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("EXTERNAL_UNAVAILABLE"));
    }

    @Test
    void candidateCannotSeeOrChangeAnotherCandidatesTarget() throws Exception {
        UUID userA = newCandidateId();
        UUID userB = newCandidateId();
        String tokenA = candidateToken(userA);
        String tokenB = candidateToken(userB);

        mvc.perform(put("/me/target")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"positionId\":\"" + POS_JAVA_BACKEND + "\"}"))
                .andExpect(status().isOk());

        mvc.perform(get("/me/target").header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TARGET_NOT_SET"));

        mvc.perform(put("/me/target")
                        .header("Authorization", "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"positionId\":\"" + POS_FRONTEND_REACT + "\"}"))
                .andExpect(status().isOk());

        CandidateTarget rowA = requireSingleTargetRow(userA);
        assertThat(rowA.getPositionId()).isEqualTo(POS_JAVA_BACKEND);
        assertThat(rowA.getJobId()).isNull();

        mvc.perform(get("/me/target").header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("POSITION"))
                .andExpect(jsonPath("$.id").value(POS_JAVA_BACKEND.toString()))
                .andExpect(jsonPath("$.name").value("Java Backend Fresher"));
    }

    @Test
    void withoutTokenIs401() throws Exception {
        mvc.perform(get("/me/target"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        mvc.perform(put("/me/target")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"positionId\":\"" + POS_JAVA_BACKEND + "\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void nonCandidateRolesAre403() throws Exception {
        assertForbiddenOnBothEndpoints(jwt.generateJwtToken(UUID.randomUUID(), Role.HR, UUID.randomUUID()));
        for (Role role : List.of(Role.MENTOR, Role.STAFF, Role.ADMIN)) {
            assertForbiddenOnBothEndpoints(jwt.generateJwtToken(UUID.randomUUID(), role, null));
        }
    }

    private void assertForbiddenOnBothEndpoints(String token) throws Exception {
        mvc.perform(get("/me/target").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        mvc.perform(put("/me/target")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"positionId\":\"" + POS_JAVA_BACKEND + "\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void setTargetArchivesActivePathOfOldTarget() throws Exception {
        UUID userId = newCandidateId();
        String token = candidateToken(userId);
        putPosition(token, POS_JAVA_BACKEND);
        newActivePath(userId, POS_JAVA_BACKEND);

        putPosition(token, POS_FRONTEND_REACT);

        assertThat(pathStatus(userId)).isEqualTo("ARCHIVED");
    }

    @Test
    void setSameTargetKeepsActivePath() throws Exception {
        UUID userId = newCandidateId();
        String token = candidateToken(userId);
        putPosition(token, POS_JAVA_BACKEND);
        newActivePath(userId, POS_JAVA_BACKEND);

        putPosition(token, POS_JAVA_BACKEND);

        assertThat(pathStatus(userId)).isEqualTo("ACTIVE");
    }

    @Test
    void setJobTargetArchivesActivePathOfPosition() throws Exception {
        UUID userId = newCandidateId();
        String token = candidateToken(userId);
        UUID jobId = UUID.randomUUID();
        when(jobSkillClient.jobRequirements(jobId))
                .thenReturn(new JobRequirements(jobId, "Backend Java Intern", List.of()));
        putPosition(token, POS_JAVA_BACKEND);
        newActivePath(userId, POS_JAVA_BACKEND);

        mvc.perform(put("/me/target")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jobId\":\"" + jobId + "\"}"))
                .andExpect(status().isOk());

        assertThat(pathStatus(userId)).isEqualTo("ARCHIVED");
    }

    @Test
    void reconcileFailureDoesNotBreakSetTarget() throws Exception {
        UUID userId = newCandidateId();
        String token = candidateToken(userId);
        doThrow(new RuntimeException("lỗi giả lập")).when(reconciler).reconcile(any());

        mvc.perform(put("/me/target")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"positionId\":\"" + POS_JAVA_BACKEND + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(POS_JAVA_BACKEND.toString()));

        assertThat(requireSingleTargetRow(userId).getPositionId()).isEqualTo(POS_JAVA_BACKEND);
    }

    @Test
    void setTargetWithoutPathDoesNothingBad() throws Exception {
        UUID userId = newCandidateId();

        putPosition(candidateToken(userId), POS_JAVA_BACKEND);

        assertThat(requireSingleTargetRow(userId).getPositionId()).isEqualTo(POS_JAVA_BACKEND);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM learning.learning_paths WHERE user_id = ?",
                Integer.class, userId)).isZero();
    }

    @Test
    void jobSkillClientFailureArchivesNothing() throws Exception {
        UUID userId = newCandidateId();
        String token = candidateToken(userId);
        UUID jobId = UUID.randomUUID();
        putPosition(token, POS_JAVA_BACKEND);
        newActivePath(userId, POS_JAVA_BACKEND);
        when(jobSkillClient.jobRequirements(jobId))
                .thenThrow(new LearningException(
                        LearningErrorCode.EXTERNAL_UNAVAILABLE,
                        LearningErrorCode.EXTERNAL_UNAVAILABLE.defaultMessage()));

        mvc.perform(put("/me/target")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jobId\":\"" + jobId + "\"}"))
                .andExpect(status().isServiceUnavailable());

        assertThat(pathStatus(userId)).isEqualTo("ACTIVE");
    }

    private void putPosition(String token, UUID positionId) throws Exception {
        mvc.perform(put("/me/target")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"positionId\":\"" + positionId + "\"}"))
                .andExpect(status().isOk());
    }

    private void newActivePath(UUID userId, UUID positionId) {
        writer.create(userId, TargetType.POSITION, positionId, 10,
                List.of(new PlannedStep(1, UUID.randomUUID(), "C1", true)), Map.of());
    }

    private String pathStatus(UUID userId) {
        return jdbc.queryForObject("SELECT status FROM learning.learning_paths WHERE user_id = ?",
                String.class, userId);
    }

    private UUID newCandidateId() {
        UUID id = UUID.randomUUID();
        testUserIds.add(id);
        return id;
    }

    private String candidateToken(UUID userId) {
        return jwt.generateJwtToken(userId, Role.CANDIDATE, null);
    }

    private CandidateTarget requireSingleTargetRow(UUID userId) {
        List<CandidateTarget> rows = candidateTargetRepository.findAll().stream()
                .filter(row -> userId.equals(row.getUserId()))
                .toList();
        assertThat(rows).hasSize(1);
        return rows.get(0);
    }
}
