package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.rikkei.jobs.learning.exception.LearningErrorCode;
import com.rikkei.jobs.learning.exception.LearningException;
import com.rikkei.jobs.learning.repository.EnrollmentRepository;
import com.rikkei.jobs.learning.service.CohortSyncService;
import com.rikkei.jobs.learning.service.EnrollmentRefreshJob;
import com.rikkei.jobs.learning.service.EnrollmentRefreshService;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.test.context.ActiveProfiles;

/** Kiểm thử {@link EnrollmentRefreshJob}: cách ly lỗi từng người, bật/tắt bằng cấu hình, cron hợp lệ. */
class RefreshJobTest {

    @Test
    void loiMotNguoiKhongChanNguoiKhac() {
        EnrollmentRepository repo = mock(EnrollmentRepository.class);
        EnrollmentRefreshService svc = mock(EnrollmentRefreshService.class);
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID c = UUID.randomUUID();
        when(repo.findUserIdsWithOpenEnrollments()).thenReturn(List.of(a, b, c));
        doThrow(new LearningException(LearningErrorCode.EXTERNAL_UNAVAILABLE)).when(svc).sync(b);

        EnrollmentRefreshJob job = new EnrollmentRefreshJob(repo, svc, mock(CohortSyncService.class));

        assertThatCode(job::runOnce).doesNotThrowAnyException();
        verify(svc).sync(a);
        verify(svc).sync(b);
        verify(svc).sync(c);
    }

    @Test
    void danhSachRongKhongGoiService() {
        EnrollmentRepository repo = mock(EnrollmentRepository.class);
        EnrollmentRefreshService svc = mock(EnrollmentRefreshService.class);
        when(repo.findUserIdsWithOpenEnrollments()).thenReturn(List.of());

        new EnrollmentRefreshJob(repo, svc, mock(CohortSyncService.class)).runOnce();

        verifyNoInteractions(svc);
    }

    @Test
    void runOnceBackfillsCohortForUsersWithoutOne() {
        EnrollmentRepository repo = mock(EnrollmentRepository.class);
        EnrollmentRefreshService svc = mock(EnrollmentRefreshService.class);
        CohortSyncService cohort = mock(CohortSyncService.class);
        when(repo.findUserIdsWithOpenEnrollments()).thenReturn(List.of(UUID.randomUUID()));
        when(cohort.backfillMissing()).thenReturn(3);

        new EnrollmentRefreshJob(repo, svc, cohort).runOnce();

        verify(cohort).backfillMissing();
    }

    @Test
    void runOnceBackfillsEvenWhenEnrollmentSyncFails() {
        EnrollmentRepository repo = mock(EnrollmentRepository.class);
        EnrollmentRefreshService svc = mock(EnrollmentRefreshService.class);
        CohortSyncService cohort = mock(CohortSyncService.class);
        UUID a = UUID.randomUUID();
        when(repo.findUserIdsWithOpenEnrollments()).thenReturn(List.of(a));
        doThrow(new LearningException(LearningErrorCode.EXTERNAL_UNAVAILABLE)).when(svc).sync(a);

        assertThatCode(() -> new EnrollmentRefreshJob(repo, svc, cohort).runOnce()).doesNotThrowAnyException();

        verify(cohort).backfillMissing();
    }

    @Test
    void runOnceSurvivesBackfillFailure() {
        EnrollmentRepository repo = mock(EnrollmentRepository.class);
        EnrollmentRefreshService svc = mock(EnrollmentRefreshService.class);
        CohortSyncService cohort = mock(CohortSyncService.class);
        UUID a = UUID.randomUUID();
        when(repo.findUserIdsWithOpenEnrollments()).thenReturn(List.of(a));
        when(cohort.backfillMissing()).thenThrow(new IllegalStateException("lỗi giả lập"));

        assertThatCode(() -> new EnrollmentRefreshJob(repo, svc, cohort).runOnce()).doesNotThrowAnyException();

        verify(svc).sync(a);
        verify(cohort).backfillMissing();
    }

    @Test
    void cronHopLe() {
        assertThat(CronExpression.isValidExpression("0 0 2 * * *")).isTrue();
    }

    @Nested
    @SpringBootTest(properties = "app.jwt.secret=test_secret_test_secret_test_secret_test_secret")
    @ActiveProfiles("h2")
    class MacDinhTat {
        @Autowired ApplicationContext ctx;
        @Autowired Environment env;

        @Test
        void khongCoBeanJobKhiTat() {
            assertThat(ctx.getBeanNamesForType(EnrollmentRefreshJob.class)).isEmpty();
        }

        @Test
        void cronCauHinhMacDinhHopLe() {
            String cron = env.getProperty("app.learning.refresh-cron");
            assertThat(cron).isNotBlank();
            assertThat(CronExpression.isValidExpression(cron)).isTrue();
        }
    }

    @Nested
    @SpringBootTest(properties = {
        "app.jwt.secret=test_secret_test_secret_test_secret_test_secret",
        "app.learning.refresh-enabled=true"})
    @ActiveProfiles("h2")
    class KhiBat {
        @Autowired ApplicationContext ctx;
        @MockBean EnrollmentRefreshService refreshService;

        @Test
        void coDungMotBeanJob() {
            assertThat(ctx.getBeanNamesForType(EnrollmentRefreshJob.class)).hasSize(1);
        }
    }
}
