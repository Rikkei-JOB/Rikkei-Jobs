package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.learning.config.AppProperties;
import com.rikkei.jobs.learning.config.LearningConfig;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class AppPropertiesTest {

    private final ApplicationContextRunner contextRunner =
            new ApplicationContextRunner().withUserConfiguration(LearningConfig.class);

    @Test
    void bindsServiceUrlsAndInternalKeyFromProperties() {
        contextRunner
                .withPropertyValues(
                        "app.profile.base-url=http://profile.test",
                        "app.company.base-url=http://company.test",
                        "app.internal.service-key=khoa-thu")
                .run(context -> {
                    assertThat(context).hasSingleBean(AppProperties.class);
                    AppProperties properties = context.getBean(AppProperties.class);
                    assertThat(properties.getProfile().getBaseUrl()).isEqualTo("http://profile.test");
                    assertThat(properties.getCompany().getBaseUrl()).isEqualTo("http://company.test");
                    assertThat(properties.getInternal().getServiceKey()).isEqualTo("khoa-thu");
                });
    }

    @Test
    void leavesPropertiesEmptyWhenNotConfigured() {
        contextRunner.run(context -> {
            assertThat(context).hasSingleBean(AppProperties.class);
            AppProperties properties = context.getBean(AppProperties.class);
            assertThat(properties.getProfile().getBaseUrl()).isEmpty();
            assertThat(properties.getCompany().getBaseUrl()).isEmpty();
            assertThat(properties.getInternal().getServiceKey()).isEmpty();
        });
    }

    @Test
    void bindsLmsIdentityAndLearningSettingsFromProperties() {
        contextRunner
                .withPropertyValues(
                        "app.lms.base-url=http://lms.test",
                        "app.lms.service-key=khoa-lms",
                        "app.identity.base-url=http://identity.test",
                        "app.learning.course-evidence-weight=0.7",
                        "app.learning.refresh-enabled=true",
                        "app.learning.refresh-cron=0 30 3 * * *")
                .run(context -> {
                    assertThat(context).hasSingleBean(AppProperties.class);
                    AppProperties properties = context.getBean(AppProperties.class);
                    assertThat(properties.getLms().getBaseUrl()).isEqualTo("http://lms.test");
                    assertThat(properties.getLms().getServiceKey()).isEqualTo("khoa-lms");
                    assertThat(properties.getIdentity().getBaseUrl()).isEqualTo("http://identity.test");
                    assertThat(properties.getLearning().getCourseEvidenceWeight())
                            .isEqualByComparingTo(new BigDecimal("0.7"));
                    assertThat(properties.getLearning().isRefreshEnabled()).isTrue();
                    assertThat(properties.getLearning().getRefreshCron()).isEqualTo("0 30 3 * * *");
                });
    }

    @Test
    void usesDefaultsForLmsIdentityAndLearningWhenNotConfigured() {
        contextRunner.run(context -> {
            assertThat(context).hasSingleBean(AppProperties.class);
            AppProperties properties = context.getBean(AppProperties.class);
            assertThat(properties.getLms().getBaseUrl()).isEmpty();
            assertThat(properties.getLms().getServiceKey()).isEmpty();
            assertThat(properties.getIdentity().getBaseUrl()).isEmpty();
            assertThat(properties.getLearning().getCourseEvidenceWeight()).isEqualByComparingTo(BigDecimal.ONE);
            assertThat(properties.getLearning().isRefreshEnabled()).isFalse();
            assertThat(properties.getLearning().getRefreshCron()).isEqualTo("0 0 2 * * *");
        });
    }
}
