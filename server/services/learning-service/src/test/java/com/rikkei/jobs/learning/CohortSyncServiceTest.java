package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.rikkei.jobs.learning.client.CohortInfo;
import com.rikkei.jobs.learning.client.ProfileCohortClient;
import com.rikkei.jobs.learning.entity.CandidateCohort;
import com.rikkei.jobs.learning.exception.LearningErrorCode;
import com.rikkei.jobs.learning.exception.LearningException;
import com.rikkei.jobs.learning.repository.CandidateCohortRepository;
import com.rikkei.jobs.learning.service.impl.CohortSyncServiceImpl;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

/** Kiểm thử thuần Mockito cho {@link CohortSyncServiceImpl}. */
@ExtendWith(MockitoExtension.class)
class CohortSyncServiceTest {

    private static final UUID USER_ID = UUID.randomUUID();

    @Mock
    private ProfileCohortClient profileCohortClient;
    @Mock
    private CandidateCohortRepository repository;

    private CohortSyncServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new CohortSyncServiceImpl(profileCohortClient, repository);
    }

    private void stubInfo() {
        when(profileCohortClient.find(USER_ID))
                .thenReturn(Optional.of(new CohortInfo("Nguyễn Văn A", "K25-JAVA", "Java Web")));
    }

    @Test
    void insertsWhenMissing() {
        stubInfo();
        when(repository.updateCohort(eq(USER_ID), any(), any(), any(), any())).thenReturn(0);

        service.sync(USER_ID);

        ArgumentCaptor<CandidateCohort> captor = ArgumentCaptor.forClass(CandidateCohort.class);
        verify(repository).save(captor.capture());
        CandidateCohort saved = captor.getValue();
        assertThat(saved.getUserId()).isEqualTo(USER_ID);
        assertThat(saved.getFullName()).isEqualTo("Nguyễn Văn A");
        assertThat(saved.getClassCode()).isEqualTo("K25-JAVA");
        assertThat(saved.getCourseName()).isEqualTo("Java Web");
        assertThat(saved.getSyncedAt()).isNotNull();
    }

    @Test
    void updatesWhenExists() {
        stubInfo();
        when(repository.updateCohort(eq(USER_ID), any(), any(), any(), any())).thenReturn(1);

        service.sync(USER_ID);

        verify(repository).updateCohort(
                eq(USER_ID), eq("Nguyễn Văn A"), eq("K25-JAVA"), eq("Java Web"), any(Instant.class));
        verify(repository, never()).save(any());
    }

    @Test
    void stripsWhitespace() {
        when(profileCohortClient.find(USER_ID))
                .thenReturn(Optional.of(new CohortInfo("  Trần B ", " K1 ", "\tJava\n")));
        when(repository.updateCohort(eq(USER_ID), any(), any(), any(), any())).thenReturn(1);

        service.sync(USER_ID);

        verify(repository).updateCohort(eq(USER_ID), eq("Trần B"), eq("K1"), eq("Java"), any(Instant.class));
    }

    @Test
    void doesNothingWhenProfileMissing() {
        when(profileCohortClient.find(USER_ID)).thenReturn(Optional.empty());

        service.sync(USER_ID);

        verify(repository, never()).updateCohort(any(), any(), any(), any(), any());
        verify(repository, never()).save(any());
    }

    @Test
    void retriesUpdateOnDuplicateInsert() {
        stubInfo();
        when(repository.updateCohort(eq(USER_ID), any(), any(), any(), any())).thenReturn(0, 1);
        when(repository.save(any(CandidateCohort.class))).thenThrow(new DataIntegrityViolationException("trùng"));

        service.sync(USER_ID);

        verify(repository, times(2)).updateCohort(eq(USER_ID), any(), any(), any(), any());
        verify(repository, times(1)).save(any(CandidateCohort.class));
    }

    @Test
    void backfillContinuesAfterOneFailure() {
        UUID u1 = UUID.randomUUID();
        UUID u2 = UUID.randomUUID();
        UUID u3 = UUID.randomUUID();
        when(repository.findUserIdsWithoutCohort()).thenReturn(List.of(u1, u2, u3));
        when(profileCohortClient.find(u1)).thenReturn(Optional.of(new CohortInfo("A", "C1", "K1")));
        when(profileCohortClient.find(u2)).thenThrow(new LearningException(LearningErrorCode.EXTERNAL_UNAVAILABLE));
        when(profileCohortClient.find(u3)).thenReturn(Optional.of(new CohortInfo("C", "C3", "K3")));
        when(repository.updateCohort(any(), any(), any(), any(), any())).thenReturn(1);

        int synced = service.backfillMissing();

        assertThat(synced).isEqualTo(2);
        verify(repository).updateCohort(eq(u1), any(), any(), any(), any());
        verify(repository).updateCohort(eq(u3), any(), any(), any(), any());
    }
}
