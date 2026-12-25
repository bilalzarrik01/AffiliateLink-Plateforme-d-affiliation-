package com.affiliatelink.affiliate.service;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

import org.springframework.beans.factory.annotation.Autowired;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import com.affiliatelink.common.BusinessTelemetry;
import org.springframework.stereotype.Service;

@Service
public class PostbackRateLimiter {
    private static final long WINDOW_NANOS = TimeUnit.MINUTES.toNanos(1);
    private static final long SECOND_NANOS = TimeUnit.SECONDS.toNanos(1);

    private final Counter rejections;
    private final int requestsPerMinute;
    private final LongSupplier nanoTime;
    private final ConcurrentHashMap<Long, Deque<Long>> requestsByAdvertiser = new ConcurrentHashMap<>();

    @Autowired
    public PostbackRateLimiter(AffiliateRules rules, MeterRegistry meters) {
        this(rules.postback().requestsPerMinute(), System::nanoTime, meters.counter("affiliate.postbacks.limites"));
    }

    PostbackRateLimiter(int requestsPerMinute, LongSupplier nanoTime, Counter rejections) {
        if (requestsPerMinute < 1) {
            throw new IllegalArgumentException("Postback limit must be greater than zero");
        }
        this.requestsPerMinute = requestsPerMinute;
        this.nanoTime = nanoTime;
        this.rejections = rejections;
    }

    public Decision tryAcquire(Long advertiserId) {
        Deque<Long> timestamps = requestsByAdvertiser.computeIfAbsent(advertiserId, ignored -> new ArrayDeque<>());
        synchronized (timestamps) {
            long now = nanoTime.getAsLong();
            while (!timestamps.isEmpty() && now - timestamps.peekFirst() >= WINDOW_NANOS) {
                timestamps.removeFirst();
            }
            if (timestamps.size() >= requestsPerMinute) {
                long remainingNanos = WINDOW_NANOS - (now - timestamps.peekFirst());
                long retryAfterSeconds = (remainingNanos + SECOND_NANOS - 1) / SECOND_NANOS;
                rejections.increment();
                BusinessTelemetry.LOG.info("Postback limite");
                return new Decision(false, retryAfterSeconds);
            }
            timestamps.addLast(now);
            return new Decision(true, 0);
        }
    }

    public record Decision(boolean allowed, long retryAfterSeconds) {
    }
}
