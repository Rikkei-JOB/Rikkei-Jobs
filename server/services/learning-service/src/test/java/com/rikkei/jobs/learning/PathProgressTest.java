package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.learning.util.PathProgress;
import org.junit.jupiter.api.Test;

class PathProgressTest {

    @Test
    void percentRoundsHalfUp() {
        assertThat(PathProgress.percent(0, 0)).isZero();
        assertThat(PathProgress.percent(1, 3)).isEqualTo(33);
        assertThat(PathProgress.percent(2, 3)).isEqualTo(67);
        assertThat(PathProgress.percent(1, 8)).isEqualTo(13);
        assertThat(PathProgress.percent(1, 2)).isEqualTo(50);
        assertThat(PathProgress.percent(4, 4)).isEqualTo(100);
    }
}
