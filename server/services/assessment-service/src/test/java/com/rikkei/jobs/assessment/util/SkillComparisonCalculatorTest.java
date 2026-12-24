package com.rikkei.jobs.assessment.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rikkei.jobs.assessment.dto.response.ComparisonFlag;
import com.rikkei.jobs.assessment.util.SkillComparisonCalculator.Result;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/** Kiểm thử đơn vị cho {@link SkillComparisonCalculator}. */
class SkillComparisonCalculatorTest {

    @Test
    void compare_self70AndMeasured82_returnsMinus12AndMatch() {
        Result result = SkillComparisonCalculator.compare(new BigDecimal("82"), new BigDecimal("70"));

        assertThat(result.gap()).isEqualByComparingTo("-12");
        assertThat(result.flag()).isEqualTo(ComparisonFlag.MATCH);
    }

    @Test
    void compare_self90AndMeasured60_returnsPlus30AndOver() {
        Result result = SkillComparisonCalculator.compare(new BigDecimal("60"), new BigDecimal("90"));

        assertThat(result.gap()).isEqualByComparingTo("30");
        assertThat(result.flag()).isEqualTo(ComparisonFlag.OVER);
    }

    @Test
    void compare_self20AndMeasured60_returnsMinus40AndUnder() {
        Result result = SkillComparisonCalculator.compare(new BigDecimal("60"), new BigDecimal("20"));

        assertThat(result.gap()).isEqualByComparingTo("-40");
        assertThat(result.flag()).isEqualTo(ComparisonFlag.UNDER);
    }

    @Test
    void compare_exactPositiveThreshold15_returnsMatch() {
        Result result = SkillComparisonCalculator.compare(new BigDecimal("60"), new BigDecimal("75"));

        assertThat(result.gap()).isEqualByComparingTo("15");
        assertThat(result.flag()).isEqualTo(ComparisonFlag.MATCH);
    }

    @Test
    void compare_exactNegativeThresholdMinus15_returnsMatch() {
        Result result = SkillComparisonCalculator.compare(new BigDecimal("60"), new BigDecimal("45"));

        assertThat(result.gap()).isEqualByComparingTo("-15");
        assertThat(result.flag()).isEqualTo(ComparisonFlag.MATCH);
    }

    @Test
    void compare_justAbovePositiveThreshold_returnsOverWithoutRounding() {
        Result result = SkillComparisonCalculator.compare(new BigDecimal("60"), new BigDecimal("75.000001"));

        assertThat(result.gap()).isEqualByComparingTo("15.000001");
        assertThat(result.flag()).isEqualTo(ComparisonFlag.OVER);
    }

    @Test
    void compare_justBelowNegativeThreshold_returnsUnderWithoutRounding() {
        Result result = SkillComparisonCalculator.compare(new BigDecimal("60"), new BigDecimal("44.999999"));

        assertThat(result.gap()).isEqualByComparingTo("-15.000001");
        assertThat(result.flag()).isEqualTo(ComparisonFlag.UNDER);
    }

    @Test
    void compare_bothZero_returnsZeroAndMatch() {
        Result result = SkillComparisonCalculator.compare(new BigDecimal("0"), new BigDecimal("0"));

        assertThat(result.gap()).isEqualByComparingTo("0");
        assertThat(result.flag()).isEqualTo(ComparisonFlag.MATCH);
    }

    @Test
    void compare_selfZeroAndMeasured100_returnsMinus100AndUnder() {
        Result result = SkillComparisonCalculator.compare(new BigDecimal("100"), new BigDecimal("0"));

        assertThat(result.gap()).isEqualByComparingTo("-100");
        assertThat(result.flag()).isEqualTo(ComparisonFlag.UNDER);
    }

    @Test
    void compare_self100AndMeasuredZero_returnsPlus100AndOver() {
        Result result = SkillComparisonCalculator.compare(new BigDecimal("0"), new BigDecimal("100"));

        assertThat(result.gap()).isEqualByComparingTo("100");
        assertThat(result.flag()).isEqualTo(ComparisonFlag.OVER);
    }

    @Test
    void compare_differentScalesWithEqualValue_returnsZeroAndMatch() {
        Result result = SkillComparisonCalculator.compare(new BigDecimal("70"), new BigDecimal("70.000000"));

        assertThat(result.gap()).isEqualByComparingTo("0");
        assertThat(result.gap().scale()).isEqualTo(6);
        assertThat(result.flag()).isEqualTo(ComparisonFlag.MATCH);
    }

    @Test
    void compare_measuredNull_returnsNullGapAndNullFlag() {
        Result result = SkillComparisonCalculator.compare(null, new BigDecimal("70"));

        assertThat(result.gap()).isNull();
        assertThat(result.flag()).isNull();
    }

    @Test
    void compare_measuredNullAndSelfZero_returnsNullGapAndNullFlag() {
        Result result = SkillComparisonCalculator.compare(null, BigDecimal.ZERO);

        assertThat(result.gap()).isNull();
        assertThat(result.flag()).isNull();
    }

    @Test
    void compare_selfNull_throwsIllegalArgumentException() {
        assertThatThrownBy(() -> SkillComparisonCalculator.compare(new BigDecimal("60"), null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("tự đánh giá");
    }

    @Test
    void compare_bothNull_throwsIllegalArgumentException() {
        assertThatThrownBy(() -> SkillComparisonCalculator.compare(null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
