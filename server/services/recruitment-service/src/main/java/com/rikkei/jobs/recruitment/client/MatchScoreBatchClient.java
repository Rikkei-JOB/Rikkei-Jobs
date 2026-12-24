package com.rikkei.jobs.recruitment.client;

import com.rikkei.jobs.recruitment.config.RecruitmentDependencyException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class MatchScoreBatchClient {
    public record Score(UUID userId, BigDecimal score, Instant computedAt, boolean stale) {}
    private record Request(List<UUID> userIds) {}
    private record Response(List<Score> items) {}
    private final RestClient client;
    private final String key;
    public MatchScoreBatchClient(RestClient.Builder builder,
        @Value("${app.recruitment.match-base-url}") String base,
        @Value("${app.recruitment.company-service-key:}") String key,
        @Value("${app.recruitment.match-connect-timeout-ms:2000}") int connect,
        @Value("${app.recruitment.match-read-timeout-ms:5000}") int read) {
        var factory=new org.springframework.http.client.SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connect); factory.setReadTimeout(read);
        this.client=builder.clone().baseUrl(base).requestFactory(factory).build(); this.key=key;
    }
    public Map<UUID,Score> get(UUID job, List<UUID> users, String bearer, boolean refresh) {
        if(users.isEmpty()) return Map.of();
        if(users.size()>100 || users.stream().anyMatch(Objects::isNull)) throw new IllegalArgumentException("Maximum 100 user IDs");
        if(key==null || key.isBlank()) throw failure();
        try {
            var response=client.post().uri("/internal/jobs/{id}/match-scores"+(refresh?"/refresh":""),job)
                .header("Authorization",bearer).header("X-Internal-Key",key).body(new Request(users))
                .retrieve().body(Response.class);
            if(response==null || response.items()==null) throw failure();
            var result=new HashMap<UUID,Score>();
            for(var item:response.items()) {
                if(item==null || item.userId()==null || !users.contains(item.userId()) || item.score()==null
                    || item.score().signum()<0 || item.score().compareTo(BigDecimal.valueOf(100))>0
                    || item.computedAt()==null || result.put(item.userId(),item)!=null) throw failure();
            }
            return result;
        } catch(RestClientException ex) { throw failure(); }
    }
    private RecruitmentDependencyException failure() {
        return new RecruitmentDependencyException(503,"MATCH_UNAVAILABLE","Không lấy được điểm khớp. Vui lòng thử lại.");
    }
}
