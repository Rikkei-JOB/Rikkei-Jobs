package com.rikkei.jobs.recruitment.client;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;
import com.rikkei.jobs.recruitment.config.RecruitmentDependencyException;

@Component
public class HttpLmsIdentityClient implements LmsIdentityClient {
    private record Identity(UUID userId,String lmsUserId) {}
    private final RestClient client;
    public HttpLmsIdentityClient(RestClient.Builder builder,
        @Value("${app.recruitment.identity-base-url}") String url,
        @Value("${app.recruitment.identity-service-key:}") String key) {
        client=RecruitmentHttpSupport.client(builder,url).mutate().defaultHeader("X-Internal-Key",key).build();
    }
    public String lmsUserId(UUID id) {
        try {
            var result=client.get().uri("/internal/users/{id}/lms-identity",id).retrieve().body(Identity.class);
            if(result==null || !id.equals(result.userId()) || result.lmsUserId()==null || result.lmsUserId().isBlank())
                throw new RecruitmentDependencyException(502,"INVALID_LMS_IDENTITY","Ứng viên chưa có định danh LMS hợp lệ");
            return result.lmsUserId();
        } catch(RestClientException e) {throw RecruitmentHttpSupport.failure(e,false);}
    }
}
