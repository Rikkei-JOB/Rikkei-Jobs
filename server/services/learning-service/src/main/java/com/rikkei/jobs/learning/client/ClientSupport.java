package com.rikkei.jobs.learning.client;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** Tiện ích dựng {@link RestClient} dùng chung cho các client HTTP của learning-service. */
public final class ClientSupport {

    private ClientSupport() {
    }

    /** Dựng {@link RestClient} với connect timeout và read timeout cùng bằng {@code timeout}. */
    public static RestClient restClient(String baseUrl, Duration timeout) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(timeout).build());
        factory.setReadTimeout(timeout);
        RestClient.Builder builder = RestClient.builder().requestFactory(factory);
        if (baseUrl != null) {
            builder.baseUrl(baseUrl);
        }
        return builder.build();
    }
}
