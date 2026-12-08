package com.rikkei.jobs.recruitment.client;
import com.rikkei.jobs.recruitment.config.RecruitmentDependencyException;
import com.fasterxml.jackson.databind.JsonNode;
import com.rikkei.jobs.common.config.exception.BadRequestException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;

@Component
public class HttpInternshipPmClient implements InternshipPmClient {
    private final RestClient client;
    public HttpInternshipPmClient(RestClient.Builder builder,
        @Value("${app.recruitment.pm-base-url:http://localhost:9000}") String baseUrl,
        @Value("${app.recruitment.pm-service-key:dev-key}") String key) {
        var factory=new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build());
        factory.setReadTimeout(Duration.ofSeconds(5));
        client=builder.baseUrl(baseUrl).requestFactory(factory).defaultHeader("X-Service-Key",key).build();
    }
    public void ensureMember(String batchId,String lmsUserId) {
        try {
            var body=client.post().uri("/pm/batches/{batchId}/members",batchId)
                .body(Map.of("lmsUserId",lmsUserId)).retrieve().toEntity(JsonNode.class);
            if(body.getStatusCode().value()!=201) throw unavailable();
            var member=body.getBody();
            if (member==null || !batchId.equals(member.path("batchId").asText())
                    || !lmsUserId.equals(member.path("lmsUserId").asText())) throw unavailable();
        } catch(RestClientResponseException e) {
            if(e.getStatusCode().value()==409) {
                try {
                    var error=e.getResponseBodyAs(JsonNode.class);
                    if(error!=null && "ALREADY_MEMBER".equals(error.path("code").asText())) return;
                } catch(RestClientException ignored) { /* Not a valid ALREADY_MEMBER response. */ }
            }
            if(e.getStatusCode().value()==404) throw new BadRequestException("Mã đợt hoặc học viên LMS không tồn tại");
            throw unavailable();
        } catch(RestClientException e) {throw unavailable();}
    }
    public List<BatchOption> batches() {
        try {
            var result=client.get().uri("/pm/batches").retrieve().body(BatchOption[].class);
            if(result==null || Arrays.stream(result).anyMatch(b->b==null || b.batchId()==null || b.batchId().isBlank()
                || b.batchName()==null) || Arrays.stream(result).map(BatchOption::batchId).distinct().count()!=result.length)
                throw unavailable();
            return List.of(result);
        } catch(RestClientException e) {throw unavailable();}
    }
    private RecruitmentDependencyException unavailable() {
        return new RecruitmentDependencyException(503,"EXTERNAL_UNAVAILABLE","Không thể xác nhận thành viên IOC. Vui lòng thử lại.");
    }
}
