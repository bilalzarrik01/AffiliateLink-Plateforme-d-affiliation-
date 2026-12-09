package com.affiliatelink.security.jwt;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.springframework.context.annotation.Lazy;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import com.affiliatelink.security.authorization.Role;

@Service
public class JwtTokenService {

    private final JwtEncoder jwtEncoder;
    private final JwtProperties jwtProperties;

    JwtTokenService(@Lazy JwtEncoder jwtEncoder, JwtProperties jwtProperties) {
        Duration accessTtl = jwtProperties.accessTtl();
        if (accessTtl == null || accessTtl.compareTo(Duration.ofSeconds(1)) < 0) {
            throw new IllegalArgumentException("JWT access token duration must be at least one second");
        }
        this.jwtEncoder = jwtEncoder;
        this.jwtProperties = jwtProperties;
    }

    public String issueAccessToken(Long profileId, Role role, long securityVersion) {
        Instant issuedAt = Instant.now();
        Instant expiresAt = issuedAt.plus(jwtProperties.accessTtl());

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(jwtProperties.issuer())
                .audience(List.of(jwtProperties.audience()))
                .subject(profileId.toString())
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .claim("role", role.name())
                .claim("securityVersion", securityVersion)
                .build();

        JwtEncoderParameters parameters = JwtEncoderParameters.from(claims);
        return jwtEncoder.encode(parameters).getTokenValue();
    }
}
