package com.rikkei.jobs.profile.service.badge;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.profile.service.badge.BadgeFacts.SkillFact;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;

/**
 * Kiểm thử đơn vị cho mô hình {@link BadgeRule} và {@link BadgeRuleParser} (DG-03 M3).
 */
class BadgeRuleParserTest {

    private final BadgeRuleParser parser = new BadgeRuleParser();

    @Test
    void parse_validSkillScoreRule_normalizesSkillCodeAndParsesFields() {
        String json = """
                {"type":"SKILL_SCORE","skillCode":"  java ","minScore":85,"minSources":2}
                """;

        Optional<BadgeRule> result = parser.parse(json);

        assertThat(result).contains(new SkillScoreRule("JAVA", new BigDecimal("85"), 2));
    }

    @Test
    void parse_skillScoreRuleWithoutMinSources_defaultsMinSourcesToOne() {
        String json = """
                {"type":"SKILL_SCORE","skillCode":"java","minScore":80}
                """;

        Optional<BadgeRule> result = parser.parse(json);

        assertThat(result).contains(new SkillScoreRule("JAVA", new BigDecimal("80"), 1));
    }

    @Test
    void parse_validInternshipFinalScoreRule_parsesMinScore() {
        String json = """
                {"type":"INTERNSHIP_FINAL_SCORE","minScore":7}
                """;

        Optional<BadgeRule> result = parser.parse(json);

        assertThat(result).contains(new InternshipFinalScoreRule(new BigDecimal("7")));
    }

    @Test
    void parse_doubleEncodedJsonString_unwrapsOnceAndParsesRule() throws Exception {
        String rawRule = "{\"type\":\"SKILL_SCORE\",\"skillCode\":\"JAVA\",\"minScore\":85,\"minSources\":2}";
        String doubleWrapped = new ObjectMapper().writeValueAsString(rawRule);

        Optional<BadgeRule> result = parser.parse(doubleWrapped);

        assertThat(result).contains(new SkillScoreRule("JAVA", new BigDecimal("85"), 2));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            "   ",
            "{",
            "[]",
            "\"\"",
            "{\"minScore\":85}",
            "{\"type\":\"NOPE\"}",
            "{\"type\":\"SKILL_SCORE\",\"skillCode\":\"   \",\"minScore\":85,\"minSources\":2}",
            "{\"type\":\"SKILL_SCORE\",\"minScore\":85,\"minSources\":2}",
            "{\"type\":\"SKILL_SCORE\",\"skillCode\":\"JAVA\",\"minScore\":-1,\"minSources\":2}",
            "{\"type\":\"SKILL_SCORE\",\"skillCode\":\"JAVA\",\"minScore\":101,\"minSources\":2}",
            "{\"type\":\"SKILL_SCORE\",\"skillCode\":\"JAVA\",\"minScore\":\"85\",\"minSources\":2}",
            "{\"type\":\"SKILL_SCORE\",\"skillCode\":\"JAVA\",\"minScore\":85,\"minSources\":0}",
            "{\"type\":\"SKILL_SCORE\",\"skillCode\":\"JAVA\",\"minScore\":85,\"minSources\":-1}",
            "{\"type\":\"SKILL_SCORE\",\"skillCode\":\"JAVA\",\"minScore\":85,\"minSources\":1.5}",
            "{\"type\":\"INTERNSHIP_FINAL_SCORE\",\"minScore\":-0.1}",
            "{\"type\":\"INTERNSHIP_FINAL_SCORE\",\"minScore\":10.5}",
            "{\"type\":\"INTERNSHIP_FINAL_SCORE\"}"
    })
    void parse_invalidOrUnknownInput_returnsEmptyWithoutThrowing(String invalidJson) {
        assertThatNoException().isThrownBy(() -> {
            Optional<BadgeRule> result = parser.parse(invalidJson);
            assertThat(result).isEmpty();
        });
    }

    @Test
    void skillScoreRule_isMet_checksScoreThresholdSourceCountAndPresence() {
        SkillScoreRule rule = new SkillScoreRule("JAVA", new BigDecimal("85"), 2);

        BadgeFacts exactMatch = new BadgeFacts(
                Map.of("JAVA", new SkillFact(new BigDecimal("85.000000"), 2)),
                List.of());
        BadgeFacts belowThreshold = new BadgeFacts(
                Map.of("JAVA", new SkillFact(new BigDecimal("84.999999"), 2)),
                List.of());
        BadgeFacts insufficientSources = new BadgeFacts(
                Map.of("JAVA", new SkillFact(new BigDecimal("90.000000"), 1)),
                List.of());
        BadgeFacts missingSkill = new BadgeFacts(
                Map.of("SQL", new SkillFact(new BigDecimal("95.000000"), 3)),
                List.of());
        BadgeFacts nullVerifiedScore = new BadgeFacts(
                Map.of("JAVA", new SkillFact(null, 2)),
                List.of());

        assertThat(rule.isMet(exactMatch)).isTrue();
        assertThat(rule.isMet(belowThreshold)).isFalse();
        assertThat(rule.isMet(insufficientSources)).isFalse();
        assertThat(rule.isMet(missingSkill)).isFalse();
        assertThat(rule.isMet(nullVerifiedScore)).isFalse();
    }

    @Test
    void internshipFinalScoreRule_isMet_checksAnyScoreAtLeastThreshold() {
        InternshipFinalScoreRule rule = new InternshipFinalScoreRule(new BigDecimal("7"));

        BadgeFacts singlePass = new BadgeFacts(Map.of(), List.of(new BigDecimal("7")));
        BadgeFacts singleBelow = new BadgeFacts(Map.of(), List.of(new BigDecimal("6.99")));
        BadgeFacts emptyList = new BadgeFacts(Map.of(), List.of());
        BadgeFacts mixedScores = new BadgeFacts(Map.of(), List.of(new BigDecimal("3"), new BigDecimal("9")));
        BadgeFacts withNullElement = new BadgeFacts(Map.of(), Arrays.asList(null, new BigDecimal("7.0")));

        assertThat(rule.isMet(singlePass)).isTrue();
        assertThat(rule.isMet(singleBelow)).isFalse();
        assertThat(rule.isMet(emptyList)).isFalse();
        assertThat(rule.isMet(mixedScores)).isTrue();
        assertThat(rule.isMet(withNullElement)).isTrue();
    }

    @Test
    void describe_formatsPlainNumbersWithoutTrailingZeros() {
        SkillScoreRule skillRule = new SkillScoreRule("JAVA", new BigDecimal("85.0"), 2);
        InternshipFinalScoreRule internshipRule = new InternshipFinalScoreRule(new BigDecimal("7.00"));

        assertThat(skillRule.describe())
                .isEqualTo("Kỹ năng JAVA từ 85 điểm trở lên, có ít nhất 2 nguồn xác thực");
        assertThat(internshipRule.describe())
                .isEqualTo("Điểm tổng kết thực tập IOC từ 7 trở lên (thang 10)");
    }
}
