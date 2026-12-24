package com.rikkei.jobs.recruitment;
import com.rikkei.jobs.recruitment.client.*;
import com.rikkei.jobs.recruitment.config.*;
import com.rikkei.jobs.recruitment.service.CompanyGoogleConnectionService;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.web.client.RestClient;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
class MeetProviderConfigurationTest {
    final ApplicationContextRunner runner=new ApplicationContextRunner()
        .withUserConfiguration(MeetProviderConfiguration.class,HttpMeetRoomClient.class,GoogleOAuthCrypto.class)
        .withBean(RestClient.Builder.class,RestClient::builder).withBean(Clock.class,Clock::systemUTC)
        .withBean(GoogleOAuthClient.class,()->mock(GoogleOAuthClient.class))
        .withBean(CompanyGoogleConnectionService.class,()->mock(CompanyGoogleConnectionService.class))
        .withBean(org.springframework.boot.autoconfigure.jdbc.DataSourceProperties.class,()->{
            var p=new org.springframework.boot.autoconfigure.jdbc.DataSourceProperties();p.setUrl("jdbc:postgresql://127.0.0.1/unused");return p;
        });
    @Test void defaultsToMock(){runner.run(ctx->assertThat(ctx).hasSingleBean(MeetRoomClient.class).hasSingleBean(HttpMeetRoomClient.class).doesNotHaveBean(GoogleMeetRoomClient.class));}
    @Test void choosesGoogleWithEncryptionKeyWithoutAGlobalAccount(){
        runner.withPropertyValues("app.recruitment.meet-provider=google",
            "app.recruitment.google-oauth.encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")
            .run(ctx->assertThat(ctx).hasSingleBean(GoogleMeetRoomClient.class).doesNotHaveBean(HttpMeetRoomClient.class)
                .doesNotHaveBean(GoogleMeetTokenClient.class));
    }
    @Test void rejectsMissingEncryptionKey(){
        runner.withPropertyValues("app.recruitment.meet-provider=google").run(ctx->{
            assertThat(ctx).hasFailed();assertThat(ctx.getStartupFailure()).hasStackTraceContaining("GOOGLE_OAUTH_ENCRYPTION_KEY");
        });
    }
    @Test void rejectsUnknownProvider(){runner.withPropertyValues("app.recruitment.meet-provider=gogle").run(ctx->assertThat(ctx).hasFailed());}
}
