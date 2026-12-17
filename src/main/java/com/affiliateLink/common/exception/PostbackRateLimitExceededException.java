package com.affiliatelink.common.exception;

public class PostbackRateLimitExceededException extends RuntimeException {
    private final long retryAfterSeconds;

    public PostbackRateLimitExceededException(long retryAfterSeconds) {
        super("Postback rate limit exceeded");
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }
}
