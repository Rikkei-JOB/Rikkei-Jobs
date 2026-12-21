package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.rikkei.jobs.learning.client.CohortInfo;
import com.rikkei.jobs.learning.client.ProfileCohortClient;
import com.rikkei.jobs.learning.repository.CandidateCohortRepository;
import com.rikkei.jobs.learning.service.CohortStartupBackfill;
import com.rikkei.jobs.learning.service.CohortSyncService;
import com.rikkei.jobs.learning.service.impl.CohortSyncServiceImpl;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** Kiểm thử bù cohort khi khởi động: một lần, bất đồng bộ, nuốt lỗi, bật/tắt theo cờ. */
class CohortStartupBackfillTest {

    @Test
    void callsBackfillOnceInBackgroundThread() throws Exception {
        CohortSyncService sync = mock(CohortSyncService.class);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(1);
        when(sync.backfillMissing()).thenAnswer(inv -> {
            release.await(5, TimeUnit.SECONDS);
            done.countDown();
            return 1;
        });
        ExecutorService ex = Executors.newSingleThreadExecutor();
        CohortStartupBackfill handler = new CohortStartupBackfill(sync, ex);

        long start = System.nanoTime();
        handler.onReady(); // phải trả về ngay dù backfillMissing đang bị chặn
        assertThat(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)).isLessThan(2000);
        assertThat(done.getCount()).isEqualTo(1); // chưa chạy xong => không chờ

        release.countDown();
        assertThat(done.await(5, TimeUnit.SECONDS)).isTrue();
        ex.shutdown();
        verify(sync, times(1)).backfillMissing();
    }

    @Test
    void swallowsFailure() {
        CohortSyncService sync = mock(CohortSyncService.class);
        when(sync.backfillMissing()).thenThrow(new IllegalStateException("lỗi giả lập"));
        CohortStartupBackfill handler = new CohortStartupBackfill(sync, directExecutor());

        assertThatCode(handler::onReady).doesNotThrowAnyException();
        verify(sync).backfillMissing();
    }

    @Test
    void beanPresenceFollowsFlags() {
        ApplicationContextRunner cond = new ApplicationContextRunner()
                .withBean(CohortSyncService.class, () -> mock(CohortSyncService.class))
                .withUserConfiguration(CohortStartupBackfill.class);

        cond.withPropertyValues("app.learning.refresh-enabled=true")
                .run(c -> assertThat(c).hasSingleBean(CohortStartupBackfill.class));
        cond.withPropertyValues("app.learning.refresh-enabled=true", "app.learning.cohort-backfill-on-startup=false")
                .run(c -> assertThat(c).doesNotHaveBean(CohortStartupBackfill.class));
        cond.withPropertyValues("app.learning.refresh-enabled=false")
                .run(c -> assertThat(c).doesNotHaveBean(CohortStartupBackfill.class));
        cond.run(c -> assertThat(c).doesNotHaveBean(CohortStartupBackfill.class));
    }

    private static ExecutorService directExecutor() {
        return new java.util.concurrent.AbstractExecutorService() {
            public void shutdown() { }
            public List<Runnable> shutdownNow() { return List.of(); }
            public boolean isShutdown() { return false; }
            public boolean isTerminated() { return false; }
            public boolean awaitTermination(long t, TimeUnit u) { return true; }
            public void execute(Runnable r) { r.run(); }
        };
    }

    @Test
    void backfillCountsOnlyActuallyWrittenCohorts() {
        ProfileCohortClient client = mock(ProfileCohortClient.class);
        CandidateCohortRepository repo = mock(CandidateCohortRepository.class);
        UUID found = UUID.randomUUID();
        UUID missing = UUID.randomUUID();
        when(repo.findUserIdsWithoutCohort()).thenReturn(List.of(found, missing));
        when(client.find(found)).thenReturn(Optional.of(new CohortInfo("A", "C1", "K1")));
        when(client.find(missing)).thenReturn(Optional.empty());
        when(repo.updateCohort(any(), any(), any(), any(), any())).thenReturn(1);

        int filled = new CohortSyncServiceImpl(client, repo).backfillMissing();

        assertThat(filled).isEqualTo(1);
        verify(repo, never()).save(any());
    }
}
