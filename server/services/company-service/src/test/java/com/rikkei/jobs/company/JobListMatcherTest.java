package com.rikkei.jobs.company;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.rikkei.jobs.company.client.ProfileSkillClient;
import com.rikkei.jobs.company.config.exception.CompanyErrorCode;
import com.rikkei.jobs.company.config.exception.CompanyException;
import com.rikkei.jobs.company.entity.JobSkill;
import com.rikkei.jobs.company.repository.JobSkillRepository;
import com.rikkei.jobs.company.service.impl.JobListMatcher;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class JobListMatcherTest {

    private static final UUID JAVA = UUID.fromString("00000000-0000-0000-0001-000000000001");
    private static final UUID REACT = UUID.fromString("00000000-0000-0000-0001-000000000005");

    private ProfileSkillClient profile;
    private JobSkillRepository jobSkills;
    private JobListMatcher matcher;

    private UUID candidateId;
    private UUID backend;
    private UUID frontend;

    @BeforeEach
    void setUp() {
        profile = mock(ProfileSkillClient.class);
        jobSkills = mock(JobSkillRepository.class);
        matcher = new JobListMatcher(profile, jobSkills);
        candidateId = UUID.randomUUID();
        backend = UUID.randomUUID();
        frontend = UUID.randomUUID();
    }

    @Test
    void scoresEachJobWithOneProfileCall() {
        when(profile.verifiedScores(candidateId, "Bearer t"))
                .thenReturn(Map.of(JAVA, new BigDecimal("60")));
        when(jobSkills.findByJobIdIn(any())).thenReturn(List.of(
                new JobSkill(backend, JAVA, true, 60),
                new JobSkill(frontend, REACT, true, 50),
                new JobSkill(frontend, JAVA, false, 40)));

        Map<UUID, Integer> result = matcher.scores(List.of(backend, frontend), candidateId, "Bearer t");

        assertThat(result).isEqualTo(Map.of(backend, 100, frontend, 30));
        verify(profile, times(1)).verifiedScores(candidateId, "Bearer t");
        verify(jobSkills, times(1)).findByJobIdIn(any());
    }

    @Test
    void jobWithoutSkillsScoresZero() {
        UUID emptyJob = UUID.randomUUID();
        when(profile.verifiedScores(candidateId, "Bearer t"))
                .thenReturn(Map.of(JAVA, new BigDecimal("60")));
        when(jobSkills.findByJobIdIn(any())).thenReturn(List.of());

        Map<UUID, Integer> result = matcher.scores(List.of(emptyJob), candidateId, "Bearer t");

        assertThat(result).containsEntry(emptyJob, 0).hasSize(1);
    }

    @Test
    void missingVerifiedSkillCountsAsZero() {
        when(profile.verifiedScores(candidateId, "Bearer t")).thenReturn(Map.of());
        when(jobSkills.findByJobIdIn(any())).thenReturn(List.of(
                new JobSkill(backend, JAVA, true, 60),
                new JobSkill(frontend, REACT, true, 50),
                new JobSkill(frontend, JAVA, false, 40)));

        Map<UUID, Integer> result = matcher.scores(List.of(backend, frontend), candidateId, "Bearer t");

        assertThat(result).isEqualTo(Map.of(backend, 0, frontend, 0));
    }

    @Test
    void emptyJobIdsSkipsProfileCall() {
        Map<UUID, Integer> result = matcher.scores(List.of(), candidateId, "Bearer t");

        assertThat(result).isEmpty();
        verify(profile, never()).verifiedScores(any(), any());
        verify(jobSkills, never()).findByJobIdIn(any());
    }

    @Test
    void profileFailurePropagates() {
        when(profile.verifiedScores(candidateId, "Bearer t"))
                .thenThrow(new CompanyException(CompanyErrorCode.EXTERNAL_UNAVAILABLE, "x"));

        assertThatThrownBy(() -> matcher.scores(List.of(backend), candidateId, "Bearer t"))
                .isInstanceOf(CompanyException.class);
    }
}
