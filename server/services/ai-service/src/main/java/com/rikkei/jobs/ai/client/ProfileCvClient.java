package com.rikkei.jobs.ai.client;

import com.rikkei.jobs.ai.config.ProfileProperties;
import com.rikkei.jobs.ai.exception.ExternalUnavailableException;
import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/** Đọc CV, ghi đoạn văn đã chấp nhận (AI-02) và đọc kỹ năng (AI-04) ở profile-service, chuyển tiếp token của ứng viên. */
@Slf4j
@Component
public class ProfileCvClient {

    private final RestClient restClient;

    public record Cv(UUID id, String targetPosition, List<Section> sections) {
    }

    public record Section(String section, boolean included, List<Item> items) {
    }

    /** profileDetail: nội dung theo hồ sơ, không phải bản AI đã chấp nhận trước đó. */
    public record Item(UUID id, String title, String subtitle, String period, String profileDetail, Boolean verified,
                       boolean selected) {
    }

    public record Skill(String name) {
    }

    /** Một kỹ năng trong hồ sơ năng lực, thang 100; verifiedScore null khi chưa có bằng chứng. */
    public record SkillScore(Skill skill, BigDecimal verifiedScore, BigDecimal selfScore) {
    }

    public ProfileCvClient(ProfileProperties properties) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.restClient = RestClient.builder().baseUrl(properties.getBaseUrl()).requestFactory(factory).build();
    }

    public Cv cv(UUID cvId, String authorization) {
        return call(() -> restClient.get().uri("/profile/cvs/{id}", cvId)
                .header(HttpHeaders.AUTHORIZATION, authorization).retrieve().body(Cv.class));
    }

    /** Tên mọi kỹ năng trong danh mục, để dò kỹ năng mô hình tự thêm. */
    public List<String> skillNames() {
        return call(() -> Arrays.stream(restClient.get().uri("/skills").retrieve().body(Skill[].class))
                .map(Skill::name).toList());
    }

    /** Kỹ năng của chính ứng viên (AI-04), bỏ kỹ năng chưa có điểm nào. */
    public List<SkillScore> skillScores(String authorization) {
        return call(() -> Arrays.stream(restClient.get().uri("/profiles/me/skills")
                        .header(HttpHeaders.AUTHORIZATION, authorization).retrieve().body(SkillScore[].class))
                .filter(s -> s.verifiedScore() != null || s.selfScore() != null).toList());
    }

    /** projectId = null: phần Giới thiệu. */
    public void saveText(UUID cvId, UUID projectId, String content, String authorization) {
        Map<String, Object> body = new HashMap<>();
        body.put("projectId", projectId);
        body.put("content", content);
        call(() -> restClient.put().uri("/profile/cvs/{id}/texts", cvId)
                .header(HttpHeaders.AUTHORIZATION, authorization).contentType(MediaType.APPLICATION_JSON)
                .body(body).retrieve().toBodilessEntity());
    }

    private static <T> T call(Supplier<T> request) {
        try {
            return request.get();
        } catch (HttpClientErrorException.NotFound e) {
            throw new ResourceNotFoundException("Không tìm thấy CV hoặc dự án.");
        } catch (Exception e) {
            log.error("Không gọi được profile-service: {}", e.getMessage());
            throw new ExternalUnavailableException("Không lấy được dữ liệu hồ sơ, vui lòng thử lại.");
        }
    }
}
