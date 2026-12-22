package com.rikkei.jobs.profile.service;

import com.rikkei.jobs.profile.dto.SourceContributionView;
import com.rikkei.jobs.profile.entity.EvidenceSource;
import com.rikkei.jobs.profile.entity.SkillLevel;
import com.rikkei.jobs.profile.service.CompositeScoreCalculator.SourceEvidence;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CompositeScoreCalculatorTest {

    private static final Instant AS_OF = Instant.parse("2026-11-11T00:00:00Z");
    private static final Instant RECENT = Instant.parse("2026-10-20T00:00:00Z");

    private final CompositeScoreCalculator calculator =
            new CompositeScoreCalculator(new SkillScoreCalculator());

    @Test
    void threeSourcesDefaultWeights() {
        // (85×30 + 80×20 + 70×25) / (30 + 20 + 25) = 5900 / 75 = 78.666667
        var result = calculator.calculate(List.of(
                recentEvidence(EvidenceSource.MENTOR, "70"),
                recentEvidence(EvidenceSource.LMS, "85"),
                recentEvidence(EvidenceSource.EXAM, "80")
        ), defaultWeights(), AS_OF);

        assertEquals(new BigDecimal("78.666667"), result.verifiedScore());
        assertEquals(SkillLevel.GOOD, result.level());
        assertEquals(3, result.sourceCount());
        assertEquals(List.of(
                new SourceContributionView(
                        EvidenceSource.LMS,
                        new BigDecimal("85.000000"),
                        new BigDecimal("30"),
                        new BigDecimal("34.000000")),
                new SourceContributionView(
                        EvidenceSource.EXAM,
                        new BigDecimal("80.000000"),
                        new BigDecimal("20"),
                        new BigDecimal("21.333333")),
                new SourceContributionView(
                        EvidenceSource.MENTOR,
                        new BigDecimal("70.000000"),
                        new BigDecimal("25"),
                        new BigDecimal("23.333333"))
        ), result.sources());
    }

    @Test
    void changedWeightsChangeResult() {
        // (85×30 + 80×30 + 70×15) / (30 + 30 + 15) = 6000 / 75 = 80
        var result = calculator.calculate(List.of(
                recentEvidence(EvidenceSource.LMS, "85"),
                recentEvidence(EvidenceSource.EXAM, "80"),
                recentEvidence(EvidenceSource.MENTOR, "70")
        ), weights("30", "30", "25", "15"), AS_OF);

        assertEquals(new BigDecimal("80.000000"), result.verifiedScore());
        assertEquals(SkillLevel.GOOD, result.level());
        assertEquals(3, result.sourceCount());
    }

    @Test
    void sourceWithoutEvidenceLeavesDenominator() {
        var result = calculator.calculate(List.of(
                recentEvidence(EvidenceSource.LMS, "85")
        ), defaultWeights(), AS_OF);

        assertEquals(new BigDecimal("85.000000"), result.verifiedScore());
        assertEquals(SkillLevel.EXCELLENT, result.level());
        assertEquals(1, result.sourceCount());
        assertEquals(1, result.sources().size());
        assertEquals(new BigDecimal("85.000000"), result.sources().getFirst().share());
    }

    @Test
    void withinSourceUsesHs01Formula() {
        // LMS theo HS-01: (80×0.7 + 60×0.3×0.5) / (0.7 + 0.15) = 65 / 0.85 = 76.470588
        var result = calculator.calculate(List.of(
                new SourceEvidence(EvidenceSource.LMS, new BigDecimal("80"), new BigDecimal("0.7"), RECENT, true),
                new SourceEvidence(
                        EvidenceSource.LMS,
                        new BigDecimal("60"),
                        new BigDecimal("0.3"),
                        Instant.parse("2025-01-01T00:00:00Z"),
                        true),
                recentEvidence(EvidenceSource.EXAM, "70")
        ), defaultWeights(), AS_OF);

        BigDecimal expectedLmsScore = new BigDecimal("76.470588");
        BigDecimal expectedComposite = expectedLmsScore.multiply(new BigDecimal("30"))
                .add(new BigDecimal("70").multiply(new BigDecimal("20")))
                .divide(new BigDecimal("50"), 6, RoundingMode.HALF_UP);

        assertEquals(expectedLmsScore, result.sources().get(0).score());
        assertEquals(new BigDecimal("70.000000"), result.sources().get(1).score());
        assertEquals(expectedComposite, result.verifiedScore());
        assertEquals(SkillLevel.GOOD, result.level());
    }

    @Test
    void selfAndUnverifiedIgnored() {
        var baseline = calculator.calculate(List.of(
                recentEvidence(EvidenceSource.LMS, "85"),
                recentEvidence(EvidenceSource.EXAM, "80"),
                recentEvidence(EvidenceSource.MENTOR, "70")
        ), defaultWeights(), AS_OF);

        var withNoise = calculator.calculate(List.of(
                recentEvidence(EvidenceSource.LMS, "85"),
                recentEvidence(EvidenceSource.EXAM, "80"),
                recentEvidence(EvidenceSource.MENTOR, "70"),
                new SourceEvidence(EvidenceSource.SELF, new BigDecimal("100"), BigDecimal.ONE, RECENT, true),
                new SourceEvidence(EvidenceSource.INTERNSHIP, new BigDecimal("100"), BigDecimal.ONE, RECENT, false),
                new SourceEvidence(EvidenceSource.LMS, new BigDecimal("100"), BigDecimal.ONE, RECENT, false)
        ), defaultWeights(), AS_OF);

        assertEquals(baseline, withNoise);
        assertFalse(withNoise.sources().stream().anyMatch(s -> s.source() == EvidenceSource.SELF));
    }

    @Test
    void zeroWeightOnlySourceGivesNoScore() {
        var result = calculator.calculate(List.of(
                recentEvidence(EvidenceSource.MENTOR, "90")
        ), weights("30", "30", "40", "0"), AS_OF);

        assertNull(result.verifiedScore());
        assertNull(result.level());
        assertEquals(1, result.sourceCount());
        assertEquals(1, result.sources().size());
        assertEquals(BigDecimal.ZERO, result.sources().getFirst().weight());
        assertEquals(new BigDecimal("0.000000"), result.sources().getFirst().share());
    }

    @Test
    void levelUsesUnroundedValue() {
        // (85×30 + 84.999999×20) / (30 + 20) = 4249.99998 / 50 = 84.9999996 < 85
        var result = calculator.calculate(List.of(
                recentEvidence(EvidenceSource.LMS, "85"),
                recentEvidence(EvidenceSource.EXAM, "84.999999")
        ), defaultWeights(), AS_OF);

        assertEquals(new BigDecimal("85.000000"), result.verifiedScore());
        assertEquals(SkillLevel.GOOD, result.level());
    }

    @Test
    void missingSourceWeightDefaultsToZeroButCountsSource() {
        var partialWeights = Map.of(EvidenceSource.LMS, new BigDecimal("100"));

        var result = calculator.calculate(List.of(
                recentEvidence(EvidenceSource.INTERNSHIP, "95"),
                recentEvidence(EvidenceSource.LMS, "80")
        ), partialWeights, AS_OF);

        assertEquals(new BigDecimal("80.000000"), result.verifiedScore());
        assertEquals(2, result.sourceCount());
        assertEquals(List.of(EvidenceSource.LMS, EvidenceSource.INTERNSHIP),
                result.sources().stream().map(SourceContributionView::source).toList());
        assertEquals(BigDecimal.ZERO, result.sources().get(1).weight());
        assertEquals(new BigDecimal("0.000000"), result.sources().get(1).share());
    }

    @Test
    void emptyProfileHasNoScoreAndEmptySources() {
        var result = calculator.calculate(List.of(), defaultWeights(), AS_OF);

        assertNull(result.verifiedScore());
        assertNull(result.level());
        assertEquals(0, result.sourceCount());
        assertTrue(result.sources().isEmpty());
    }

    private static SourceEvidence recentEvidence(EvidenceSource source, String score) {
        return new SourceEvidence(source, new BigDecimal(score), BigDecimal.ONE, RECENT, true);
    }

    private static Map<EvidenceSource, BigDecimal> defaultWeights() {
        return weights("30", "20", "25", "25");
    }

    private static Map<EvidenceSource, BigDecimal> weights(
            String lms, String exam, String internship, String mentor) {
        Map<EvidenceSource, BigDecimal> map = new EnumMap<>(EvidenceSource.class);
        map.put(EvidenceSource.LMS, new BigDecimal(lms));
        map.put(EvidenceSource.EXAM, new BigDecimal(exam));
        map.put(EvidenceSource.INTERNSHIP, new BigDecimal(internship));
        map.put(EvidenceSource.MENTOR, new BigDecimal(mentor));
        return map;
    }
}
