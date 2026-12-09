package com.rikkei.jobs.recruitment.config;

import com.rikkei.jobs.recruitment.client.*;
import com.rikkei.jobs.recruitment.service.MeetRoomProvisioningStore;
import java.time.Clock;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
public class MeetProviderConfiguration {
    @Bean String validatedMeetProvider(@Value("${app.recruitment.meet-provider:mock}") String provider) {
        if (!Set.of("mock", "google").contains(provider))
            throw new IllegalArgumentException("MEET_PROVIDER must be mock or google");
        return provider;
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "app.recruitment.meet-provider", havingValue = "google")
    static class GoogleProvider {
        @Bean GoogleMeetProperties googleMeetProperties(
            @Value("${app.recruitment.google-meet.client-id:}") String id,
            @Value("${app.recruitment.google-meet.client-secret:}") String secret,
            @Value("${app.recruitment.google-meet.refresh-token:}") String refresh) {
            return new GoogleMeetProperties(id, secret, refresh);
        }
        @Bean GoogleMeetTokenClient googleMeetTokenClient(RestClient.Builder builder, GoogleMeetProperties props, Clock clock) {
            return new GoogleMeetTokenClient(client(builder, "https://oauth2.googleapis.com"), "/token",
                props.clientId(), props.clientSecret(), props.refreshToken(), clock);
        }
        @Bean GoogleMeetApi googleMeetApi(RestClient.Builder builder) {
            return new GoogleMeetApi(client(builder, "https://meet.googleapis.com"));
        }
        @Bean MeetRoomProvisioningStore meetRoomProvisioningStore(JdbcTemplate jdbc, PlatformTransactionManager manager) {
            return new MeetRoomProvisioningStore(jdbc, manager);
        }
        @Bean GoogleMeetRoomClient googleMeetRoomClient(GoogleMeetTokenClient token, GoogleMeetApi api, MeetRoomProvisioningStore store) {
            return new GoogleMeetRoomClient(token, api, store);
        }
        private static RestClient client(RestClient.Builder builder, String baseUrl) {
            var factory = new SimpleClientHttpRequestFactory();
            factory.setConnectTimeout(2000); factory.setReadTimeout(5000);
            // HttpURLConnection does not follow redirects for POST; no automatic retries.
            return builder.clone().baseUrl(baseUrl).requestFactory(factory).build();
        }
    }
}
