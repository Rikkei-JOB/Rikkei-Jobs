package com.rikkei.jobs.assessment.client;

import com.rikkei.jobs.assessment.config.EvaluationLinkException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
public class PmEvaluationAssignmentClient {
    private final RestClient pm;

    public PmEvaluationAssignmentClient(
            @Value("${app.evaluation.pm-base-url:${LMS_BASE_URL:http://localhost:9000}}") String url,
            @Value("${app.evaluation.pm-service-key:${LMS_SERVICE_KEY:dev-key}}") String serviceKey) {
        var requests = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build());
        requests.setReadTimeout(Duration.ofSeconds(5));
        pm = RestClient.builder().baseUrl(url).requestFactory(requests)
                .defaultHeader("X-Service-Key", serviceKey).build();
    }

    private record Assignment(String batchId, String mentorEmail) {}

    public boolean matches(String lmsUserId, String batchId, String mentorEmail) {
        try {
            List<Assignment> rows = pm.get().uri("/pm/students/{lmsUserId}/internships", lmsUserId)
                    .retrieve().body(new ParameterizedTypeReference<>() {});
            if (rows == null) {
                throw EvaluationLinkException.unavailable();
            }
            return rows.stream().anyMatch(row -> row != null && batchId.equals(row.batchId())
                    && row.mentorEmail() != null && mentorEmail.equalsIgnoreCase(row.mentorEmail().trim()));
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().isSameCodeAs(HttpStatus.NOT_FOUND)) {
                return false;
            }
            throw EvaluationLinkException.unavailable();
        } catch (RestClientException ex) {
            throw EvaluationLinkException.unavailable();
        }
    }
}
