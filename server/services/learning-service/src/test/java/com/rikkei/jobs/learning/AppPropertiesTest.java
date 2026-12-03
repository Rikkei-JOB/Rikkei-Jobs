package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.learning.config.AppProperties;
import com.rikkei.jobs.learning.config.LearningConfig;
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
}
