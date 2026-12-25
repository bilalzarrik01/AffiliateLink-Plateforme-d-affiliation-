package com.affiliatelink.affiliate.service;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("app.affiliate")
public record AffiliateRules(@DefaultValue("30d") Duration attributionWindow,
        @DefaultValue("10m") Duration billableClickInterval, @DefaultValue Postback postback) {

    public AffiliateRules {
        if (attributionWindow.isNegative() || attributionWindow.isZero()
                || billableClickInterval.isNegative() || billableClickInterval.isZero()) {
            throw new IllegalArgumentException("Affiliate time windows must be positive");
        }
    }

    public record Postback(@DefaultValue("60") int requestsPerMinute) {
        public Postback {
            if (requestsPerMinute < 1) {
                throw new IllegalArgumentException("Postback limit must be greater than zero");
            }
        }
    }
}
