package com.rikkei.jobs.recruitment.client;

import com.rikkei.jobs.common.config.exception.ConflictException;
import com.rikkei.jobs.recruitment.config.RecruitmentDependencyException;
import com.rikkei.jobs.recruitment.dto.integration.CompanyInterviewer;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class HttpCompanyInterviewerClient implements CompanyInterviewerClient {
    private final RestClient client;
    private final String serviceKey;

    public HttpCompanyInterviewerClient(RestClient.Builder builder,
            @Value("${app.recruitment.company-base-url}") String baseUrl,
            @Value("${app.recruitment.company-service-key:}") String serviceKey) {
        this.client = RecruitmentHttpSupport.client(builder, baseUrl);
        this.serviceKey = serviceKey;
    }

    @Override
    public CompanyInterviewer resolve(UUID companyId, UUID interviewerId) {
        if (serviceKey.isBlank()) {
            throw new RecruitmentDependencyException(503, "DEPENDENCY_NOT_CONFIGURED", "Kết nối dịch vụ công ty chưa được cấu hình.");
        }
        try {
            return client.get().uri("/internal/companies/{companyId}/interviewers/{interviewerId}", companyId, interviewerId)
                .header("X-Internal-Key", serviceKey).retrieve().body(CompanyInterviewer.class);
        } catch (HttpClientErrorException.NotFound ex) {
            throw new ConflictException("HR đã chọn không còn khả dụng. Vui lòng chọn lại.");
        } catch (RestClientException ex) {
            throw RecruitmentHttpSupport.failure(ex, false);
        }
    }
}
