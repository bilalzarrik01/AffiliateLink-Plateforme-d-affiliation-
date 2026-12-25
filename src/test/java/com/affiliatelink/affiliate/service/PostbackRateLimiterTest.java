package com.affiliatelink.affiliate.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

class PostbackRateLimiterTest {
    @Test
    void enforcesIndependentAdvertiserWindowsAndRecoversAfterOneMinute() {
        AtomicLong time = new AtomicLong();
        SimpleMeterRegistry meters = new SimpleMeterRegistry();
        var rejections = meters.counter("affiliate.postbacks.limites");
        PostbackRateLimiter limiter = new PostbackRateLimiter(5, time::get, rejections);

        for (int i = 0; i < 5; i++) {
            assertThat(limiter.tryAcquire(1L).allowed()).isTrue();
        }
        assertThat(limiter.tryAcquire(1L))
                .isEqualTo(new PostbackRateLimiter.Decision(false, 60));
        assertThat(limiter.tryAcquire(2L).allowed()).isTrue();

        time.set(Duration.ofMinutes(1).toNanos());
        assertThat(limiter.tryAcquire(1L).allowed()).isTrue();
        assertThat(rejections.count()).isEqualTo(1);
    }

    @Test
    void rejectsNonPositiveLimits() {
        assertThatThrownBy(() -> new AffiliateRules.Postback(0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
