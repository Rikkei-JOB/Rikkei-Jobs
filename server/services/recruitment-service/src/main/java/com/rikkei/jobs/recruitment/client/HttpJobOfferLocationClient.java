package com.rikkei.jobs.recruitment.client;

import java.util.UUID;
import com.rikkei.jobs.recruitment.dto.integration.JobOfferLocation;
import com.rikkei.jobs.recruitment.config.RecruitmentDependencyException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class HttpJobOfferLocationClient implements JobOfferLocationClient {
    private final RestClient client;
    private final String serviceKey;

    public HttpJobOfferLocationClient(RestClient.Builder builder,
        @Value("${app.recruitment.company-base-url}") String baseUrl,
        @Value("${app.recruitment.company-service-key:}") String serviceKey) {
        this.client = RecruitmentHttpSupport.client(builder, baseUrl);
        this.serviceKey = serviceKey;
    }

    @Override public JobOfferLocation getLocation(UUID jobId, UUID companyId) {
        if (serviceKey == null || serviceKey.isBlank()) {
            throw new RecruitmentDependencyException(503, "DEPENDENCY_NOT_CONFIGURED", "Kết nối dịch vụ JD chưa được cấu hình.");
        }
        try {
            return client.get().uri("/internal/jobs/{jobId}/offer-location?companyId={companyId}", jobId, companyId)
                .header("X-Internal-Key", serviceKey).retrieve().body(JobOfferLocation.class);
        } catch (RestClientException ex) {
            throw RecruitmentHttpSupport.failure(ex, false);
        }
    }
}
