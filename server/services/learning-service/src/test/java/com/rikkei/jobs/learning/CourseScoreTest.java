package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.learning.util.CourseScore;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class CourseScoreTest {

    @Test
    void doiThangDiemHopLe() {
        BigDecimal r = CourseScore.fromLms(new BigDecimal("8")).orElseThrow();
        assertThat(r).isEqualByComparingTo("80.00");
        assertThat(r.scale()).isEqualTo(2);
        assertThat(CourseScore.fromLms(BigDecimal.ZERO).orElseThrow()).isEqualByComparingTo("0.00");
        assertThat(CourseScore.fromLms(BigDecimal.TEN).orElseThrow()).isEqualByComparingTo("100.00");
    }

    @Test
    void lamTronHalfUp() {
        assertThat(CourseScore.fromLms(new BigDecimal("7.555")).orElseThrow()).isEqualByComparingTo("75.55");
        assertThat(CourseScore.fromLms(new BigDecimal("7.5555")).orElseThrow()).isEqualByComparingTo("75.56");
    }

    @Test
    void diemKhongHopLeTraVeRong() {
        assertThat(CourseScore.fromLms(null)).isEmpty();
        assertThat(CourseScore.fromLms(new BigDecimal("-0.01"))).isEmpty();
        assertThat(CourseScore.fromLms(new BigDecimal("10.01"))).isEmpty();
    }
}
