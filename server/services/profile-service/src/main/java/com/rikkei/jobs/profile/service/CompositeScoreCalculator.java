package com.rikkei.jobs.profile.service;

import com.rikkei.jobs.profile.dto.SourceContributionView;
import com.rikkei.jobs.profile.entity.EvidenceSource;
import com.rikkei.jobs.profile.entity.SkillLevel;
import com.rikkei.jobs.profile.service.SkillScoreCalculator.CalculatedSkillScore;
import com.rikkei.jobs.profile.service.SkillScoreCalculator.ScoreEvidence;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Bộ tính điểm kỹ năng tổng hợp theo từng nguồn bằng chứng xác thực (DG-03).
 * Điểm mỗi nguồn tính theo công thức HS-01 ({@link SkillScoreCalculator}), sau đó gộp theo trọng số cấu hình.
 */
@Component
public class CompositeScoreCalculator {

    private static final int SCORE_SCALE = 6;
    private static final BigDecimal ZERO_SHARE = BigDecimal.ZERO.setScale(SCORE_SCALE, RoundingMode.HALF_UP);
    private static final List<EvidenceSource> ORDERED_SOURCES = List.of(
            EvidenceSource.LMS,
            EvidenceSource.EXAM,
            EvidenceSource.INTERNSHIP,
            EvidenceSource.MENTOR
    );

    private final SkillScoreCalculator perSource;

    public CompositeScoreCalculator(SkillScoreCalculator perSource) {
        this.perSource = Objects.requireNonNull(perSource, "Bộ tính điểm theo nguồn là bắt buộc");
    }

    public CompositeResult calculate(
            List<SourceEvidence> evidences,
            Map<EvidenceSource, BigDecimal> weights,
            Instant asOf) {
        if (evidences == null || weights == null || asOf == null) {
            throw new IllegalArgumentException("Danh sách bằng chứng, trọng số nguồn và thời điểm tính là bắt buộc");
        }

        Map<EvidenceSource, List<ScoreEvidence>> grouped = new EnumMap<>(EvidenceSource.class);
        for (SourceEvidence evidence : evidences) {
            if (evidence == null || evidence.source() == null) {
                throw new IllegalArgumentException("Bằng chứng và nguồn bằng chứng là bắt buộc");
            }
            if (!evidence.verified() || evidence.source() == EvidenceSource.SELF) {
                continue;
            }
            grouped.computeIfAbsent(evidence.source(), ignored -> new ArrayList<>())
                    .add(new ScoreEvidence(
                            evidence.score(),
                            evidence.weight(),
                            evidence.recordedAt(),
                            true));
        }

        // Cộng dồn trên điểm nguồn đã làm tròn 6 chữ số từ HS-01 để khớp số hiển thị từng nguồn.
        List<RawSourceScore> rawSources = new ArrayList<>(ORDERED_SOURCES.size());
        BigDecimal numerator = BigDecimal.ZERO;
        BigDecimal denominator = BigDecimal.ZERO;

        for (EvidenceSource source : ORDERED_SOURCES) {
            List<ScoreEvidence> sourceEvidences = grouped.get(source);
            if (sourceEvidences == null || sourceEvidences.isEmpty()) {
                continue;
            }
            CalculatedSkillScore calculated = perSource.calculate(sourceEvidences, asOf);
            if (calculated.verifiedScore() == null) {
                continue;
            }
            BigDecimal weight = resolveWeight(weights, source);
            rawSources.add(new RawSourceScore(source, calculated.verifiedScore(), weight));
            numerator = numerator.add(calculated.verifiedScore().multiply(weight));
            denominator = denominator.add(weight);
        }

        int sourceCount = rawSources.size();
        boolean hasPositiveDenominator = denominator.signum() > 0;

        List<SourceContributionView> sources = new ArrayList<>(sourceCount);
        for (RawSourceScore raw : rawSources) {
            BigDecimal share = hasPositiveDenominator
                    ? raw.score().multiply(raw.weight()).divide(denominator, SCORE_SCALE, RoundingMode.HALF_UP)
                    : ZERO_SHARE;
            sources.add(new SourceContributionView(raw.source(), raw.score(), raw.weight(), share));
        }

        if (!hasPositiveDenominator) {
            return new CompositeResult(null, null, List.copyOf(sources), sourceCount);
        }

        BigDecimal verifiedScore = numerator.divide(denominator, SCORE_SCALE, RoundingMode.HALF_UP);
        SkillLevel level = perSource.levelOf(numerator, denominator);
        return new CompositeResult(verifiedScore, level, List.copyOf(sources), sourceCount);
    }

    private BigDecimal resolveWeight(Map<EvidenceSource, BigDecimal> weights, EvidenceSource source) {
        BigDecimal weight = weights.get(source);
        if (weight == null) {
            return BigDecimal.ZERO;
        }
        if (weight.signum() < 0) {
            throw new IllegalArgumentException("Trọng số nguồn không được âm: " + source);
        }
        return weight;
    }

    private record RawSourceScore(EvidenceSource source, BigDecimal score, BigDecimal weight) {
    }

    public record SourceEvidence(
            EvidenceSource source,
            BigDecimal score,
            BigDecimal weight,
            Instant recordedAt,
            boolean verified) {
    }

    public record CompositeResult(
            BigDecimal verifiedScore,
            SkillLevel level,
            List<SourceContributionView> sources,
            int sourceCount) {
    }
}
