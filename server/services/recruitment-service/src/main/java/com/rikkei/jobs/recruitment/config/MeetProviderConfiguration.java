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
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
public class MeetProviderConfiguration {
    private static final java.util.logging.Logger HTTP_WIRE_LOG =
        java.util.logging.Logger.getLogger("sun.net.www.protocol.http.HttpURLConnection");

    public static RestClient googleHttpClient(RestClient.Builder builder, String baseUrl, int connectMs, int readMs) {
        // This JDK logger dumps Authorization headers at FINE. Disable that credential-bearing wire trace.
        HTTP_WIRE_LOG.setLevel(java.util.logging.Level.OFF);
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectMs); factory.setReadTimeout(readMs);
        return builder.clone().baseUrl(baseUrl).requestFactory(factory).build();
    }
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
            return new GoogleMeetTokenClient(googleHttpClient(builder, "https://oauth2.googleapis.com", 2000, 5000), "/token",
                props.clientId(), props.clientSecret(), props.refreshToken(), clock);
        }
        @Bean GoogleMeetApi googleMeetApi(RestClient.Builder builder) {
            return new GoogleMeetApi(googleHttpClient(builder, "https://meet.googleapis.com", 2000, 5000));
        }
        @Bean MeetRoomProvisioningStore meetRoomProvisioningStore(DataSourceProperties properties) {
            return new MeetRoomProvisioningStore(properties);
        }
        @Bean GoogleMeetRoomClient googleMeetRoomClient(GoogleMeetTokenClient token, GoogleMeetApi api, MeetRoomProvisioningStore store) {
            return new GoogleMeetRoomClient(token, api, store);
        }
    }
}
