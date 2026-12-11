package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rikkei.jobs.learning.entity.SkillLevel;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SkillLevelTest {

    @ParameterizedTest
    @CsvSource({
        "0,BASIC", "39.99,BASIC", "39.999,BASIC",
        "40,FAIR", "40.00,FAIR", "69.99,FAIR", "69.999,FAIR",
        "70,GOOD", "84.99,GOOD", "84.999,GOOD",
        "85,EXCELLENT", "100,EXCELLENT", "100.00,EXCELLENT"
    })
    void fromScoreMapsBoundaries(String score, SkillLevel expected) {
        assertThat(SkillLevel.fromScore(new BigDecimal(score))).isEqualTo(expected);
    }

    @Test
    void fromScoreRejectsInvalidScores() {
        assertThatThrownBy(() -> SkillLevel.fromScore(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SkillLevel.fromScore(new BigDecimal("-0.01")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SkillLevel.fromScore(new BigDecimal("100.01")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void levelsAreDeclaredInAscendingOrder() {
        assertThat(SkillLevel.BASIC.ordinal()).isLessThan(SkillLevel.FAIR.ordinal());
        assertThat(SkillLevel.FAIR.ordinal()).isLessThan(SkillLevel.GOOD.ordinal());
        assertThat(SkillLevel.GOOD.ordinal()).isLessThan(SkillLevel.EXCELLENT.ordinal());
    }
}
