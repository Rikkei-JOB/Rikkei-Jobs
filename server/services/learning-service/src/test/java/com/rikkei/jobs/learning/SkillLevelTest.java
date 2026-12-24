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

    @ParameterizedTest
    @CsvSource({
        "0,BASIC", "39.99,BASIC",
        "40,FAIR", "69.99,FAIR",
        "70,GOOD", "84.99,GOOD",
        "85,EXCELLENT", "100,EXCELLENT"
    })
    void fromScoreLenientMapsNhuFromScoreTrongKhoang(String score, SkillLevel expected) {
        assertThat(SkillLevel.fromScoreLenient(new BigDecimal(score))).isEqualTo(expected);
    }

    @Test
    void fromScoreLenientKhoanDungVoiDiemBatThuong() {
        // null hoặc dưới 0 coi là BASIC; trên 100 coi là EXCELLENT; không ném để tránh 500.
        assertThat(SkillLevel.fromScoreLenient(null)).isEqualTo(SkillLevel.BASIC);
        assertThat(SkillLevel.fromScoreLenient(new BigDecimal("-0.01"))).isEqualTo(SkillLevel.BASIC);
        assertThat(SkillLevel.fromScoreLenient(new BigDecimal("-100"))).isEqualTo(SkillLevel.BASIC);
        assertThat(SkillLevel.fromScoreLenient(new BigDecimal("100.01"))).isEqualTo(SkillLevel.EXCELLENT);
        assertThat(SkillLevel.fromScoreLenient(new BigDecimal("1000"))).isEqualTo(SkillLevel.EXCELLENT);
    }

    @Test
    void levelsAreDeclaredInAscendingOrder() {
        assertThat(SkillLevel.BASIC.ordinal()).isLessThan(SkillLevel.FAIR.ordinal());
        assertThat(SkillLevel.FAIR.ordinal()).isLessThan(SkillLevel.GOOD.ordinal());
        assertThat(SkillLevel.GOOD.ordinal()).isLessThan(SkillLevel.EXCELLENT.ordinal());
    }
}
