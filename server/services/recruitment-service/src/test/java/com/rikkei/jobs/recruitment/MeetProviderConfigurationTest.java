package com.rikkei.jobs.recruitment;

import com.rikkei.jobs.recruitment.client.*;
import com.rikkei.jobs.recruitment.config.*;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.client.RestClient;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class MeetProviderConfigurationTest {
    final ApplicationContextRunner runner = new ApplicationContextRunner()
        .withUserConfiguration(MeetProviderConfiguration.class, HttpMeetRoomClient.class)
        .withBean(RestClient.Builder.class, RestClient::builder)
        .withBean(Clock.class, Clock::systemUTC)
        .withBean(org.springframework.boot.autoconfigure.jdbc.DataSourceProperties.class, () -> {
            var properties = new org.springframework.boot.autoconfigure.jdbc.DataSourceProperties();
            properties.setUrl("jdbc:postgresql://127.0.0.1/unused");
            return properties;
        })
        .withBean(JdbcTemplate.class, () -> mock(JdbcTemplate.class))
        .withBean(PlatformTransactionManager.class, () -> mock(PlatformTransactionManager.class));
    @Test void defaultsToMock() {
        runner.run(ctx -> assertThat(ctx).hasSingleBean(MeetRoomClient.class).hasSingleBean(HttpMeetRoomClient.class)
            .doesNotHaveBean(GoogleMeetRoomClient.class).doesNotHaveBean(GoogleMeetTokenClient.class));
    }
    @Test void choosesGoogleWithoutMockFallback() {
        runner.withPropertyValues("app.recruitment.meet-provider=google", "app.recruitment.google-meet.client-id=id",
            "app.recruitment.google-meet.client-secret=secret", "app.recruitment.google-meet.refresh-token=refresh")
            .run(ctx -> assertThat(ctx).hasSingleBean(MeetRoomClient.class).hasSingleBean(GoogleMeetRoomClient.class)
                .doesNotHaveBean(HttpMeetRoomClient.class));
    }
    @Test void rejectsIncompleteGoogleCredentials() {
        String[] names = {"client-id", "client-secret", "refresh-token"};
        for (String missing : names) {
            var configured = runner.withPropertyValues("app.recruitment.meet-provider=google");
            for (String name : names) if (!name.equals(missing))
                configured = configured.withPropertyValues("app.recruitment.google-meet." + name + "=private-value");
            configured.run(ctx -> {
                assertThat(ctx).hasFailed();
                assertThat(ctx.getStartupFailure()).hasStackTraceContaining("Google Meet requires")
                    .hasStackTraceContaining("GOOGLE_MEET_REFRESH_TOKEN");
                assertThat(ctx.getStartupFailure().toString()).doesNotContain("private-value");
            });
        }
    }
    @Test void rejectsUnknownProvider() {
        runner.withPropertyValues("app.recruitment.meet-provider=gogle").run(ctx -> assertThat(ctx).hasFailed());
    }
}
