package com.affiliatelink.security.jwt;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.security.jwt")
public record JwtProperties(
        String issuer,
        String audience,
        Duration accessTtl,
        String privateKeyPath,
        String publicKeyPath
) {
}
