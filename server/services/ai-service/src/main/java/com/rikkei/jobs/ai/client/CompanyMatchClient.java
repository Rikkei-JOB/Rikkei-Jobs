package com.rikkei.jobs.ai.client;

import com.rikkei.jobs.ai.config.CompanyProperties;
import com.rikkei.jobs.ai.exception.ExternalUnavailableException;
import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/** Đọc JD và điểm khớp (DN-06) từ company-service, chuyển tiếp token của ứng viên. */
@Slf4j
@Component
public class CompanyMatchClient {

    private static final String UNAVAILABLE = "Không lấy được danh sách việc làm, vui lòng thử lại.";

    private final RestClient restClient;

    public record SkillMatch(String skill, boolean required, int minScore, BigDecimal candidateScore) {
    }

    public record Company(UUID id, String name, String logoUrl) {
    }

    public record JobMatch(UUID jobId, String title, String city, String workMode, LocalDate deadline,
                           Company company, int score, boolean belowMinimum, List<SkillMatch> met,
                           List<SkillMatch> missing, String fingerprint) {
    }

    /** Nội dung JD gửi cho AI-03; level là tên enum của company-service. */
    public record JobInfo(UUID id, String title, String position, String level, String description, String requirements) {
    }

    private record Match(List<SkillMatch> met, List<SkillMatch> missing) {
    }

    public CompanyMatchClient(CompanyProperties properties) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(15));
        this.restClient = RestClient.builder()
                .baseUrl(properties.getBaseUrl())
                .requestFactory(factory)
                .build();
    }

    /** Tên mọi kỹ năng một JD yêu cầu (AI-02). */
    public List<String> jobSkills(UUID jobId, String authorization) {
        return skillMatches(jobId, authorization).stream().map(SkillMatch::skill).toList();
    }

    /** Mọi kỹ năng JD yêu cầu kèm điểm của ứng viên (đạt trước, chưa đạt sau). */
    public List<SkillMatch> skillMatches(UUID jobId, String authorization) {
        try {
            Match match = restClient.get()
                    .uri("/jobs/{id}/match/me", jobId)
                    .header(HttpHeaders.AUTHORIZATION, authorization)
                    .retrieve()
                    .body(Match.class);
            return Stream.concat(match.met().stream(), match.missing().stream()).toList();
        } catch (HttpClientErrorException.NotFound e) {
            throw new ResourceNotFoundException("Không tìm thấy tin tuyển dụng.");
        } catch (Exception e) {
            log.error("Không gọi được company-service /jobs/{}/match/me: {}", jobId, e.getMessage());
            throw new ExternalUnavailableException(UNAVAILABLE);
        }
    }

    /** JD đang tuyển (AI-03); JD chưa duyệt hoặc đã đóng trả 404. track=false: luyện phỏng vấn không tính là lượt xem JD. */
    public JobInfo job(UUID jobId) {
        try {
            return restClient.get().uri("/public/jobs/{id}?track=false", jobId).retrieve().body(JobInfo.class);
        } catch (HttpClientErrorException.NotFound e) {
            throw new ResourceNotFoundException("Không tìm thấy tin tuyển dụng.");
        } catch (Exception e) {
            log.error("Không gọi được company-service /public/jobs/{}: {}", jobId, e.getMessage());
            throw new ExternalUnavailableException(UNAVAILABLE);
        }
    }

    public List<JobMatch> topMatches(int limit, String authorization) {
        try {
            JobMatch[] body = restClient.get()
                    .uri("/jobs/matches/me?limit={limit}", limit)
                    .header(HttpHeaders.AUTHORIZATION, authorization)
                    .retrieve()
                    .body(JobMatch[].class);
            return body == null ? List.of() : Arrays.asList(body);
        } catch (Exception e) {
            log.error("Không gọi được company-service /jobs/matches/me: {}", e.getMessage());
            throw new ExternalUnavailableException(UNAVAILABLE);
        }
    }
}
