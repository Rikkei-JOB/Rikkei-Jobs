package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.learning.client.JobRequirement;
import com.rikkei.jobs.learning.dto.response.TargetSkillsResponse;
import com.rikkei.jobs.learning.entity.CandidateTarget;
import com.rikkei.jobs.learning.entity.TargetType;
import com.rikkei.jobs.learning.repository.CandidateTargetRepository;
import com.rikkei.jobs.learning.service.InternalTargetService;
import com.rikkei.jobs.learning.service.TargetRequirementResolver;
import com.rikkei.jobs.learning.service.TargetRequirementResolver.ResolvedTarget;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Kiểm thử thuần Mockito cho {@link InternalTargetService}: chưa chọn mục tiêu, mục tiêu JD, vị trí mẫu và lỗi. */
@ExtendWith(MockitoExtension.class)
class InternalTargetServiceTest {

    @Mock
    private CandidateTargetRepository candidateTargets;

    @Mock
    private TargetRequirementResolver resolver;

    @InjectMocks
    private InternalTargetService service;

    @Test
    void targetSkills_noTarget_returnsNullFieldsAndEmptySkills() {
        UUID userId = UUID.randomUUID();
        when(candidateTargets.findById(userId)).thenReturn(Optional.empty());

        TargetSkillsResponse response = service.targetSkills(userId);

        assertThat(response.targetType()).isNull();
        assertThat(response.targetName()).isNull();
        assertThat(response.skillIds()).isEmpty();
        verifyNoInteractions(resolver);
    }

    @Test
    void targetSkills_jobTarget_returnsJobTypeWithoutCallingResolver() {
        UUID userId = UUID.randomUUID();
        CandidateTarget target = new CandidateTarget(userId, null, UUID.randomUUID(), Instant.now());
        when(candidateTargets.findById(userId)).thenReturn(Optional.of(target));

        TargetSkillsResponse response = service.targetSkills(userId);

        assertThat(response.targetType()).isEqualTo(TargetType.JOB);
        assertThat(response.targetName()).isNull();
        assertThat(response.skillIds()).isEmpty();
        verifyNoInteractions(resolver);
    }

    @Test
    void targetSkills_positionTargetWithDuplicateSkills_returnsDistinctOrderedSkillIds() {
        UUID userId = UUID.randomUUID();
        UUID positionId = UUID.randomUUID();
        UUID firstSkill = UUID.fromString("00000000-0000-0000-0001-000000000011");
        UUID secondSkill = UUID.fromString("00000000-0000-0000-0001-000000000001");
        CandidateTarget target = new CandidateTarget(userId, positionId, null, Instant.now());
        when(candidateTargets.findById(userId)).thenReturn(Optional.of(target));
        when(resolver.resolve(userId, null))
                .thenReturn(new ResolvedTarget(
                        TargetType.POSITION,
                        positionId,
                        "Java Backend Fresher",
                        List.of(
                                new JobRequirement(firstSkill, true, 70),
                                new JobRequirement(secondSkill, false, 50),
                                new JobRequirement(firstSkill, false, 40))));

        TargetSkillsResponse response = service.targetSkills(userId);

        assertThat(response.targetType()).isEqualTo(TargetType.POSITION);
        assertThat(response.targetName()).isEqualTo("Java Backend Fresher");
        assertThat(response.skillIds()).containsExactly(firstSkill, secondSkill);
    }

    @Test
    void targetSkills_positionTargetWithoutSkills_returnsEmptySkillIds() {
        UUID userId = UUID.randomUUID();
        UUID positionId = UUID.randomUUID();
        CandidateTarget target = new CandidateTarget(userId, positionId, null, Instant.now());
        when(candidateTargets.findById(userId)).thenReturn(Optional.of(target));
        when(resolver.resolve(userId, null))
                .thenReturn(new ResolvedTarget(TargetType.POSITION, positionId, "Vị trí mới", List.of()));

        TargetSkillsResponse response = service.targetSkills(userId);

        assertThat(response.targetType()).isEqualTo(TargetType.POSITION);
        assertThat(response.targetName()).isEqualTo("Vị trí mới");
        assertThat(response.skillIds()).isEmpty();
    }

    @Test
    void targetSkills_deletedPosition_propagatesResourceNotFoundException() {
        UUID userId = UUID.randomUUID();
        UUID positionId = UUID.randomUUID();
        CandidateTarget target = new CandidateTarget(userId, positionId, null, Instant.now());
        when(candidateTargets.findById(userId)).thenReturn(Optional.of(target));
        when(resolver.resolve(userId, null))
                .thenThrow(new ResourceNotFoundException("Không tìm thấy vị trí mục tiêu"));

        ResourceNotFoundException exception =
                assertThrows(ResourceNotFoundException.class, () -> service.targetSkills(userId));

        assertThat(exception.getMessage()).isEqualTo("Không tìm thấy vị trí mục tiêu");
    }
}
