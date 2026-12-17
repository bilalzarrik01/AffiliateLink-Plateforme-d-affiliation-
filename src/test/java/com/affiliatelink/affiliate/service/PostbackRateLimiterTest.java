package com.affiliatelink.affiliate.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

class PostbackRateLimiterTest {
    @Test
    void enforcesIndependentAdvertiserWindowsAndRecoversAfterOneMinute() {
        AtomicLong time = new AtomicLong();
        PostbackRateLimiter limiter = new PostbackRateLimiter(5, time::get);

        for (int i = 0; i < 5; i++) {
            assertThat(limiter.tryAcquire(1L).allowed()).isTrue();
        }
        assertThat(limiter.tryAcquire(1L))
                .isEqualTo(new PostbackRateLimiter.Decision(false, 60));
        assertThat(limiter.tryAcquire(2L).allowed()).isTrue();

        time.set(Duration.ofMinutes(1).toNanos());
        assertThat(limiter.tryAcquire(1L).allowed()).isTrue();
    }

    @Test
    void rejectsNonPositiveLimits() {
        assertThatThrownBy(() -> new PostbackRateLimiter(0, System::nanoTime))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
