package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.learning.client.JobRequirement;
import com.rikkei.jobs.learning.client.JobRequirements;
import com.rikkei.jobs.learning.client.JobSkillClient;
import com.rikkei.jobs.learning.entity.CandidateTarget;
import com.rikkei.jobs.learning.entity.TargetType;
import com.rikkei.jobs.learning.exception.LearningErrorCode;
import com.rikkei.jobs.learning.exception.LearningException;
import com.rikkei.jobs.learning.repository.CandidateTargetRepository;
import com.rikkei.jobs.learning.service.TargetRequirementResolver;
import com.rikkei.jobs.learning.service.TargetRequirementResolver.ResolvedTarget;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.ActiveProfiles;

/** Kiểm thử tích hợp cho {@link TargetRequirementResolver} trên H2 và {@link JobSkillClient} giả lập. */
@SpringBootTest(properties = "app.jwt.secret=test_secret_test_secret_test_secret_test_secret")
@ActiveProfiles("h2")
class TargetRequirementResolverTest {

    private static final UUID POS_JAVA_BACKEND = UUID.fromString("00000000-0000-0000-0004-000000000001");
    private static final UUID SKILL_JAVA = UUID.fromString("00000000-0000-0000-0001-000000000001");
    private static final UUID SKILL_DOCKER = UUID.fromString("00000000-0000-0000-0001-000000000011");

    @Autowired TargetRequirementResolver resolver;
    @Autowired CandidateTargetRepository candidateTargetRepository;

    @MockBean JobSkillClient jobSkillClient;

    private final List<UUID> testUserIds = new ArrayList<>();

    @AfterEach
    void cleanUpCandidateTargets() {
        for (UUID id : testUserIds) {
            candidateTargetRepository.findById(id).ifPresent(candidateTargetRepository::delete);
        }
        testUserIds.clear();
    }

    @Test
    void savedPositionTargetReturnsSeededRequirements() {
        UUID userId = newCandidateId();
        candidateTargetRepository.save(new CandidateTarget(userId, POS_JAVA_BACKEND, null, Instant.now()));

        ResolvedTarget resolved = resolver.resolve(userId, null);

        assertThat(resolved.type()).isEqualTo(TargetType.POSITION);
        assertThat(resolved.id()).isEqualTo(POS_JAVA_BACKEND);
        assertThat(resolved.name()).isEqualTo("Java Backend Fresher");
        assertThat(resolved.requirements())
                .hasSize(8)
                .contains(
                        new JobRequirement(SKILL_JAVA, true, 70),
                        new JobRequirement(SKILL_DOCKER, false, 40));
        assertThat(resolved.requirements())
                .filteredOn(JobRequirement::mandatory)
                .hasSize(6);
        verifyNoInteractions(jobSkillClient);
    }

    @Test
    void savedJobTargetUsesJobClient() {
        UUID userId = newCandidateId();
        UUID jobId = UUID.randomUUID();
        candidateTargetRepository.save(new CandidateTarget(userId, null, jobId, Instant.now()));
        when(jobSkillClient.jobRequirements(jobId))
                .thenReturn(new JobRequirements(
                        jobId, "Fresher Java", List.of(new JobRequirement(SKILL_JAVA, true, 60))));

        ResolvedTarget resolved = resolver.resolve(userId, null);

        assertThat(resolved.type()).isEqualTo(TargetType.JOB);
        assertThat(resolved.id()).isEqualTo(jobId);
        assertThat(resolved.name()).isEqualTo("Fresher Java");
        assertThat(resolved.requirements())
                .containsExactly(new JobRequirement(SKILL_JAVA, true, 60));
    }

    @Test
    void previewJobOverridesSavedTargetAndDoesNotTouchIt() {
        UUID userId = newCandidateId();
        Instant chosenAt = Instant.parse("2026-12-01T10:15:30Z");
        candidateTargetRepository.save(new CandidateTarget(userId, POS_JAVA_BACKEND, null, chosenAt));

        UUID previewJobId = UUID.randomUUID();
        when(jobSkillClient.jobRequirements(previewJobId))
                .thenReturn(new JobRequirements(
                        previewJobId, "Backend Java Preview", List.of(new JobRequirement(SKILL_JAVA, true, 55))));

        ResolvedTarget resolved = resolver.resolve(userId, previewJobId);

        assertThat(resolved.type()).isEqualTo(TargetType.JOB);
        assertThat(resolved.id()).isEqualTo(previewJobId);
        assertThat(resolved.name()).isEqualTo("Backend Java Preview");
        assertThat(resolved.requirements())
                .containsExactly(new JobRequirement(SKILL_JAVA, true, 55));

        CandidateTarget unchanged = candidateTargetRepository.findById(userId).orElseThrow();
        assertThat(unchanged.getPositionId()).isEqualTo(POS_JAVA_BACKEND);
        assertThat(unchanged.getJobId()).isNull();
        assertThat(unchanged.getChosenAt()).isEqualTo(chosenAt);
    }

    @Test
    void previewWorksWithoutAnySavedTarget() {
        UUID userId = newCandidateId();
        UUID previewJobId = UUID.randomUUID();
        when(jobSkillClient.jobRequirements(previewJobId))
                .thenReturn(new JobRequirements(
                        previewJobId, "Fresher Java", List.of(new JobRequirement(SKILL_JAVA, true, 60))));

        ResolvedTarget resolved = resolver.resolve(userId, previewJobId);

        assertThat(resolved.type()).isEqualTo(TargetType.JOB);
        assertThat(resolved.id()).isEqualTo(previewJobId);
        assertThat(resolved.name()).isEqualTo("Fresher Java");
        assertThat(resolved.requirements())
                .containsExactly(new JobRequirement(SKILL_JAVA, true, 60));
        assertThat(candidateTargetRepository.findById(userId)).isEmpty();
    }

    @Test
    void noSavedTargetAndNoPreviewIsTargetNotSet() {
        UUID userId = newCandidateId();

        LearningException ex = assertThrows(LearningException.class, () -> resolver.resolve(userId, null));

        assertThat(ex.getCode()).isEqualTo(LearningErrorCode.TARGET_NOT_SET);
        verifyNoInteractions(jobSkillClient);
    }

    @Test
    void unknownJobPropagatesResourceNotFound() {
        UUID unknownPreviewJobId = UUID.randomUUID();
        when(jobSkillClient.jobRequirements(unknownPreviewJobId))
                .thenThrow(new ResourceNotFoundException("Không tìm thấy JD"));

        ResourceNotFoundException previewEx = assertThrows(
                ResourceNotFoundException.class,
                () -> resolver.resolve(newCandidateId(), unknownPreviewJobId));
        assertThat(previewEx.getMessage()).isEqualTo("Không tìm thấy JD");

        UUID savedUserId = newCandidateId();
        UUID unknownSavedJobId = UUID.randomUUID();
        candidateTargetRepository.save(new CandidateTarget(savedUserId, null, unknownSavedJobId, Instant.now()));
        when(jobSkillClient.jobRequirements(unknownSavedJobId))
                .thenThrow(new ResourceNotFoundException("Không tìm thấy JD"));

        ResourceNotFoundException savedEx = assertThrows(
                ResourceNotFoundException.class,
                () -> resolver.resolve(savedUserId, null));
        assertThat(savedEx.getMessage()).isEqualTo("Không tìm thấy JD");
    }

    @Test
    void jobClientUnavailablePropagatesLearningException() {
        UUID previewJobId = UUID.randomUUID();
        when(jobSkillClient.jobRequirements(previewJobId))
                .thenThrow(new LearningException(
                        LearningErrorCode.EXTERNAL_UNAVAILABLE,
                        LearningErrorCode.EXTERNAL_UNAVAILABLE.defaultMessage()));

        LearningException previewEx = assertThrows(
                LearningException.class,
                () -> resolver.resolve(newCandidateId(), previewJobId));
        assertThat(previewEx.getCode()).isEqualTo(LearningErrorCode.EXTERNAL_UNAVAILABLE);

        UUID savedUserId = newCandidateId();
        UUID savedJobId = UUID.randomUUID();
        candidateTargetRepository.save(new CandidateTarget(savedUserId, null, savedJobId, Instant.now()));
        when(jobSkillClient.jobRequirements(savedJobId))
                .thenThrow(new LearningException(
                        LearningErrorCode.EXTERNAL_UNAVAILABLE,
                        LearningErrorCode.EXTERNAL_UNAVAILABLE.defaultMessage()));

        LearningException savedEx = assertThrows(
                LearningException.class,
                () -> resolver.resolve(savedUserId, null));
        assertThat(savedEx.getCode()).isEqualTo(LearningErrorCode.EXTERNAL_UNAVAILABLE);
    }

    @Test
    void jobWithoutSkillsReturnsEmptyRequirements() {
        UUID userId = newCandidateId();
        UUID jobId = UUID.randomUUID();
        when(jobSkillClient.jobRequirements(jobId))
                .thenReturn(new JobRequirements(jobId, "Thực tập sinh CNTT", List.of()));

        ResolvedTarget resolved = resolver.resolve(userId, jobId);

        assertThat(resolved.type()).isEqualTo(TargetType.JOB);
        assertThat(resolved.id()).isEqualTo(jobId);
        assertThat(resolved.name()).isEqualTo("Thực tập sinh CNTT");
        assertThat(resolved.requirements()).isEmpty();
    }

    private UUID newCandidateId() {
        UUID id = UUID.randomUUID();
        testUserIds.add(id);
        return id;
    }
}
