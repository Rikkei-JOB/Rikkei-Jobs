package com.rikkei.jobs.ai.service;

import com.rikkei.jobs.ai.client.CompanyMatchClient;
import com.rikkei.jobs.ai.client.CompanyMatchClient.JobMatch;
import com.rikkei.jobs.ai.config.AiProperties;
import com.rikkei.jobs.ai.dto.response.JobRecommendationResponse;
import com.rikkei.jobs.ai.entity.AiFeature;
import com.rikkei.jobs.ai.entity.JobRecommendation;
import com.rikkei.jobs.ai.repository.JobRecommendationRepository;
import com.rikkei.jobs.common.config.exception.BadRequestException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * AI-01: gợi ý JD theo điểm khớp, top {@value #AI_TOP} có lời giải thích do AI viết.
 * Lời giải thích được dùng lại trong 24 giờ khi fingerprint (kỹ năng JD + điểm đã xác thực) không đổi.
 * Không dùng @Transactional: các lời gọi HTTP (company-service, AI) không chạy trong transaction DB.
 */
@Service
@RequiredArgsConstructor
public class JobRecommendationService {

    static final int AI_TOP = 5;
    static final int MAX_LIMIT = 20;

    private final CompanyMatchClient companyMatches;
    private final AiService aiService;
    private final JobRecommendationRepository repository;
    private final AiProperties props;
    private final Clock clock;

    public List<JobRecommendationResponse> recommend(UUID userId, String authorization, int limit, boolean refresh) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new BadRequestException("limit phải từ 1 đến " + MAX_LIMIT + ".");
        }
        List<JobMatch> matches = companyMatches.topMatches(limit, authorization);
        if (matches.isEmpty()) {
            return List.of();
        }
        Instant now = Instant.now(clock);
        Instant freshAfter = now.minus(Duration.ofHours(props.getRecommendationTtlHours()));
        Map<UUID, JobRecommendation> cached = repository
                .findByUserIdAndJobIdIn(userId, matches.stream().map(JobMatch::jobId).toList()).stream()
                .collect(Collectors.toMap(JobRecommendation::getJobId, Function.identity()));

        List<CompletableFuture<JobRecommendation>> rows = new ArrayList<>();
        for (int rank = 0; rank < matches.size(); rank++) {
            JobMatch m = matches.get(rank);
            JobRecommendation old = cached.get(m.jobId());
            boolean wantsAi = rank < AI_TOP;
            // Câu mặc định của top 5 (AI lỗi lần trước) không được giữ, để lần sau thử AI lại.
            if (!refresh && old != null && old.getCreatedAt().isAfter(freshAfter)
                    && old.getFingerprint().equals(m.fingerprint()) && (old.isAiGenerated() || !wantsAi)) {
                rows.add(CompletableFuture.completedFuture(old));
            } else if (wantsAi) {
                rows.add(aiService.completeAsync(userId, AiFeature.RECOMMEND, RecommendationText.prompt(m))
                        .thenApply(text -> row(userId, m, text, now)));
            } else {
                rows.add(CompletableFuture.completedFuture(row(userId, m, Optional.empty(), now)));
            }
        }

        List<JobRecommendation> result = rows.stream().map(CompletableFuture::join).toList();
        List<JobRecommendation> changed = result.stream().filter(r -> r.getCreatedAt().equals(now)).toList();
        if (!changed.isEmpty()) {
            repository.saveAll(changed);
        }

        List<JobRecommendationResponse> out = new ArrayList<>();
        for (int i = 0; i < matches.size(); i++) {
            JobMatch m = matches.get(i);
            JobRecommendation r = result.get(i);
            out.add(new JobRecommendationResponse(m.jobId(), m.title(),
                    m.company() == null ? null : m.company().name(),
                    m.company() == null ? null : m.company().logoUrl(),
                    m.city(), m.workMode(), m.deadline(), m.score(),
                    RecommendationText.names(m.met()), RecommendationText.names(m.missing()),
                    r.getExplanation(), r.isAiGenerated()));
        }
        return out;
    }

    private static JobRecommendation row(UUID userId, JobMatch m, Optional<String> aiText, Instant now) {
        return aiText
                .map(t -> new JobRecommendation(userId, m.jobId(), m.score(), RecommendationText.limitWords(t), true,
                        m.fingerprint(), now))
                .orElseGet(() -> new JobRecommendation(userId, m.jobId(), m.score(), RecommendationText.fallback(m),
                        false, m.fingerprint(), now));
    }
}
