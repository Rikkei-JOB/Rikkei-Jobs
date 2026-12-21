package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.rikkei.jobs.learning.client.CohortInfo;
import com.rikkei.jobs.learning.client.ProfileCohortClient;
import com.rikkei.jobs.learning.repository.CandidateCohortRepository;
import com.rikkei.jobs.learning.service.CohortBackfillResult;
import com.rikkei.jobs.learning.service.CohortStartupBackfill;
import com.rikkei.jobs.learning.service.CohortSyncService;
import com.rikkei.jobs.learning.service.impl.CohortSyncServiceImpl;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** Kiểm thử bù cohort khi khởi động: một lần, bất đồng bộ, nuốt lỗi, bật/tắt theo cờ. */
class CohortStartupBackfillTest {

    /** Bộ lập lịch giả: ghi lại (độ trễ, việc) để test tự chạy, không chờ thật. */
    private static final class FakeScheduler {
        final List<Long> delays = new ArrayList<>();
        final Deque<Runnable> queue = new ArrayDeque<>();
        final ScheduledExecutorService mock = mock(ScheduledExecutorService.class);

        FakeScheduler() {
            when(mock.schedule(any(Runnable.class), anyLong(), any(TimeUnit.class))).thenAnswer(inv -> {
                delays.add(inv.getArgument(1));
                queue.add(inv.getArgument(0));
                return null;
            });
        }

        void drain() {
            while (!queue.isEmpty()) {
                queue.poll().run();
            }
        }
    }

    private static CohortBackfillResult ok() {
        return new CohortBackfillResult(2, 0);
    }

    private static CohortBackfillResult failing() {
        return new CohortBackfillResult(0, 3);
    }

    @Test
    void onReadyReturnsImmediatelyAndRunsInBackgroundThread() throws Exception {
        CohortSyncService sync = mock(CohortSyncService.class);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(1);
        when(sync.backfill()).thenAnswer(inv -> {
            release.await(5, TimeUnit.SECONDS);
            done.countDown();
            return ok();
        });
        ScheduledExecutorService ex = Executors.newSingleThreadScheduledExecutor();
        CohortStartupBackfill handler = new CohortStartupBackfill(sync, ex, 5, 30);

        handler.onReady(); // phải trả về ngay dù backfill đang bị chặn
        assertThat(done.getCount()).isEqualTo(1);

        release.countDown();
        assertThat(done.await(5, TimeUnit.SECONDS)).isTrue();
        ex.shutdownNow();
        verify(sync, times(1)).backfill();
    }

    @Test
    void retriesAfterFailureThenStopsOnSuccess() {
        CohortSyncService sync = mock(CohortSyncService.class);
        when(sync.backfill()).thenReturn(failing(), ok());
        FakeScheduler fake = new FakeScheduler();

        new CohortStartupBackfill(sync, fake.mock, 5, 30).onReady();
        fake.drain();

        verify(sync, times(2)).backfill();
        assertThat(fake.delays).containsExactly(0L, 30L); // chạy ngay, thử lại một lần sau 30s rồi dừng
    }

    @Test
    void retriesAfterExceptionWithIncreasingDelayAndStopsAfterMax() {
        CohortSyncService sync = mock(CohortSyncService.class);
        when(sync.backfill()).thenThrow(new IllegalStateException("lỗi giả lập"));
        FakeScheduler fake = new FakeScheduler();

        new CohortStartupBackfill(sync, fake.mock, 3, 30).onReady();
        fake.drain();

        verify(sync, times(4)).backfill(); // 1 lần đầu + 3 lần thử lại
        assertThat(fake.delays).containsExactly(0L, 30L, 60L, 120L);
    }

    @Test
    void doesNotRetryWhenNothingFailed() {
        CohortSyncService sync = mock(CohortSyncService.class);
        when(sync.backfill()).thenReturn(new CohortBackfillResult(0, 0));
        FakeScheduler fake = new FakeScheduler();

        new CohortStartupBackfill(sync, fake.mock, 5, 30).onReady();
        fake.drain();

        verify(sync, times(1)).backfill();
        assertThat(fake.delays).containsExactly(0L);
    }

    @Test
    void shutdownInterruptsScheduler() {
        FakeScheduler fake = new FakeScheduler();
        new CohortStartupBackfill(mock(CohortSyncService.class), fake.mock, 5, 30).shutdown();
        verify(fake.mock).shutdownNow();
    }

    private static final String ON = "app.learning.refresh-enabled=true";
    private static final String BACKFILL_ON = "app.learning.cohort-backfill-on-startup=true";

    @Test
    void beanPresenceFollowsFlags() {
        ApplicationContextRunner cond = new ApplicationContextRunner()
                .withBean(CohortSyncService.class, () -> mock(CohortSyncService.class))
                .withUserConfiguration(CohortStartupBackfill.class);

        cond.withPropertyValues(ON, BACKFILL_ON)
                .run(c -> assertThat(c).hasSingleBean(CohortStartupBackfill.class));
        cond.withPropertyValues(ON, "app.learning.cohort-backfill-on-startup=false")
                .run(c -> assertThat(c).doesNotHaveBean(CohortStartupBackfill.class));
        cond.withPropertyValues("app.learning.refresh-enabled=false", BACKFILL_ON)
                .run(c -> assertThat(c).doesNotHaveBean(CohortStartupBackfill.class));
        cond.withPropertyValues(ON)
                .run(c -> assertThat(c).doesNotHaveBean(CohortStartupBackfill.class));
        cond.run(c -> assertThat(c).doesNotHaveBean(CohortStartupBackfill.class));
    }

    @Test
    void emptyOrInvalidFlagValuesDisableWithoutStartupFailure() {
        ApplicationContextRunner cond = new ApplicationContextRunner()
                .withBean(CohortSyncService.class, () -> mock(CohortSyncService.class))
                .withUserConfiguration(CohortStartupBackfill.class);

        cond.withPropertyValues(ON, "app.learning.cohort-backfill-on-startup=").run(c -> {
            assertThat(c).hasNotFailed();
            assertThat(c).doesNotHaveBean(CohortStartupBackfill.class);
        });
        cond.withPropertyValues("app.learning.refresh-enabled=", BACKFILL_ON).run(c -> {
            assertThat(c).hasNotFailed();
            assertThat(c).doesNotHaveBean(CohortStartupBackfill.class);
        });
        cond.withPropertyValues("app.learning.refresh-enabled=yes", BACKFILL_ON).run(c -> {
            assertThat(c).hasNotFailed();
            assertThat(c).doesNotHaveBean(CohortStartupBackfill.class);
        });
    }

    @Test
    void applicationReadyEventTriggersBackfill() {
        CohortSyncService sync = mock(CohortSyncService.class);
        when(sync.backfill()).thenReturn(ok());
        new ApplicationContextRunner()
                .withBean(CohortSyncService.class, () -> sync)
                .withUserConfiguration(CohortStartupBackfill.class)
                .withPropertyValues(ON, BACKFILL_ON)
                .run(c -> {
                    verify(sync, never()).backfill();
                    c.publishEvent(new ApplicationReadyEvent(new SpringApplication(), new String[0],
                            c.getSourceApplicationContext(), Duration.ZERO));
                    verify(sync, timeout(5000)).backfill();
                });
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
