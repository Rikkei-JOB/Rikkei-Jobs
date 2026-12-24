package com.rikkei.jobs.gateway;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RequestWindowTest {
    private final AtomicLong now = new AtomicLong();
    private final RequestWindow window = new RequestWindow(2, 2, now::get);

    @Test
    void expiresIndividualRequestsWithoutExtendingOnRejection() {
        assertThat(window.acquire("a").remaining()).isEqualTo(1);
        now.set(Duration.ofSeconds(10).toNanos());
        assertThat(window.acquire("a").remaining()).isZero();
        assertThat(window.acquire("a").retrySeconds()).isEqualTo(50);
        now.set(Duration.ofMillis(59_999).toNanos());
        assertThat(window.acquire("a").retrySeconds()).isOne();
        now.set(Duration.ofSeconds(60).toNanos());
        assertThat(window.acquire("a").allowed()).isTrue();
        assertThat(window.acquire("a").retrySeconds()).isEqualTo(10);
        now.set(Duration.ofSeconds(70).toNanos());
        assertThat(window.acquire("a").allowed()).isTrue();
    }

    @Test
    void busyIpsKeepQuotaAndIdleSlotsAreReclaimed() {
        window.acquire("a");
        window.acquire("a");
        now.set(Duration.ofSeconds(1).toNanos());
        assertThat(window.acquire("b").remaining()).isOne();
        assertThat(window.acquire("c").retrySeconds()).isEqualTo(59);
        assertThat(window.acquire("b").remaining()).isZero();
        now.set(Duration.ofMinutes(1).toNanos());
        assertThat(window.acquire("c").allowed()).isTrue();
        assertThat(window.acquire("b").allowed()).isFalse();
    }

    @Test
    void concurrentCallsCannotSpendTheSameSlot() {
        var quota = new RequestWindow(30, 2, now::get);
        long allowed = IntStream.range(0, 500).parallel().filter(i -> quota.acquire("one").allowed()).count();
        assertThat(allowed).isEqualTo(30);
    }

    @Test
    void rejectsInvalidOrUnboundedConfiguration() {
        assertThatThrownBy(() -> new RequestWindow(0, 10, now::get)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RequestWindow(300, Integer.MAX_VALUE, now::get))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
