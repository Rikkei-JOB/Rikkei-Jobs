package com.rikkei.jobs.recruitment.client;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;
import com.rikkei.jobs.recruitment.config.RecruitmentDependencyException;

@Component
public class HttpInternshipJobClient implements InternshipJobClient {
    private final RestClient client;
    public HttpInternshipJobClient(RestClient.Builder builder,
        @Value("${app.recruitment.company-base-url}") String url,
        @Value("${app.recruitment.company-service-key:}") String key) {
        client=RecruitmentHttpSupport.client(builder,url).mutate().defaultHeader("X-Internal-Key",key).build();
    }
    public Context get(UUID id) {
        try {
            var result=client.get().uri("/internal/jobs/{id}/internship-context",id).retrieve().body(Context.class);
            if(result==null || !id.equals(result.jobId()) || result.companyId()==null) throw invalid();
            return result;
        } catch(RestClientException e) {throw RecruitmentHttpSupport.failure(e,false);}
    }
    public ContextPage demands(int page,int size) {
        try {
            var result=client.get().uri("/internal/jobs/internship-demands?page={page}&size={size}",page,size)
                .retrieve().body(ContextPage.class);
            if(result==null || result.items()==null) throw invalid();
            return result;
        } catch(RestClientException e) {throw RecruitmentHttpSupport.failure(e,false);}
    }
    public List<Context> lookup(List<UUID> ids) {
        if(ids.isEmpty()) return List.of();
        try {
            var result=client.post().uri("/internal/jobs/internship-contexts").body(ids).retrieve().body(Context[].class);
            if(result==null || Arrays.stream(result).anyMatch(c->c==null || !ids.contains(c.jobId()))) throw invalid();
            return List.of(result);
        } catch(RestClientException e) {throw RecruitmentHttpSupport.failure(e,false);}
    }
    private RecruitmentDependencyException invalid() {return new RecruitmentDependencyException(502,"INVALID_JOB_CONTEXT","Dữ liệu JD không hợp lệ");}
}
