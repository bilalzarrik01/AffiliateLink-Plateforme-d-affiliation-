package com.affiliatelink.security.jwt;

import java.security.KeyPair;
import java.security.PrivateKey;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.util.function.SingletonSupplier;

import com.affiliatelink.profile.ProfileIdentity;
import com.affiliatelink.profile.ProfileIdentityApi;
import com.affiliatelink.security.authorization.Role;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;

@Service
public class JwtTokenService {
    private final JwtProperties jwtProperties;
    private final ProfileIdentityApi profiles;
    private final SingletonSupplier<Signing> signing;

    JwtTokenService(JwtKeyLoader keyLoader, JwtProperties jwtProperties, ProfileIdentityApi profiles) {
        Duration accessTtl = jwtProperties.accessTtl();
        if (accessTtl == null || accessTtl.compareTo(Duration.ofSeconds(1)) < 0) {
            throw new IllegalArgumentException("JWT access token duration must be at least one second");
        }
        this.jwtProperties = jwtProperties;
        this.profiles = profiles;
        this.signing = SingletonSupplier.of(() -> createSigning(keyLoader.loadKeyPair()));
    }

    public String issueAccessToken(Long profileId, Role role, long securityVersion) {
        Instant issuedAt = Instant.now();
        return Jwts.builder()
                .issuer(jwtProperties.issuer())
                .audience().add(jwtProperties.audience()).and()
                .subject(profileId.toString())
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(issuedAt.plus(jwtProperties.accessTtl())))
                .claim("role", role.name())
                .claim("securityVersion", securityVersion)
                .signWith(signing.obtain().privateKey(), Jwts.SIG.RS256)
                .compact();
    }

    public String issuePostbackToken(Long advertiserId, UUID jti, Instant issuedAt, Instant expiresAt) {
        return Jwts.builder()
                .issuer(jwtProperties.issuer())
                .audience().add(jwtProperties.audience()).and()
                .subject(advertiserId.toString())
                .id(jti.toString())
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(expiresAt))
                .claim("scope", "postback:write")
                .signWith(signing.obtain().privateKey(), Jwts.SIG.RS256)
                .compact();
    }

    public PostbackIdentity parsePostbackToken(String token) {
        Claims claims = parseClaims(token);
        if (!"postback:write".equals(claims.get("scope")) || claims.getId() == null) {
            throw invalidToken();
        }
        try {
            return new PostbackIdentity(parseProfileId(claims.getSubject()), UUID.fromString(claims.getId()));
        } catch (IllegalArgumentException exception) {
            throw invalidToken();
        }
    }

    public record PostbackIdentity(Long advertiserId, UUID jti) {
    }

    private Claims parseClaims(String token) {
        JwtParser parser = signing.obtain().parser();
        Jws<Claims> signedToken;
        try {
            signedToken = parser.parseSignedClaims(token);
        } catch (JwtException | IllegalArgumentException exception) {
            throw invalidToken();
        }

        Claims claims = signedToken.getPayload();
        String type = signedToken.getHeader().getType();
        if (claims.getExpiration() == null || (type != null && !"JWT".equalsIgnoreCase(type))) {
            throw invalidToken();
        }

        return claims;
    }

    public Authentication authenticate(String token) {
        Claims claims = parseClaims(token);
        if (claims.containsKey("scope")) {
            throw invalidToken();
        }

        String subject = claims.getSubject();
        long profileId = parseProfileId(subject);
        Object version = claims.get("securityVersion");
        if (!(version instanceof Integer || version instanceof Long)) {
            throw invalidToken();
        }

        ProfileIdentity profile = profiles.findById(profileId).orElseThrow(JwtTokenService::invalidToken);
        Role role = Role.fromProfileKind(profile.kind());
        if (!profile.active() || profile.securityVersion() != ((Number) version).longValue()
                || !role.name().equals(claims.get("role"))) {
            throw invalidToken();
        }

        return UsernamePasswordAuthenticationToken.authenticated(subject, null, List.of(role.authority()));
    }

    private Signing createSigning(KeyPair keys) {
        JwtParser parser = Jwts.parser()
                .verifyWith(keys.getPublic())
                .sig().clear().add(Jwts.SIG.RS256).and()
                .zip().clear().and()
                .requireIssuer(jwtProperties.issuer())
                .requireAudience(jwtProperties.audience())
                .build();
        return new Signing(keys.getPrivate(), parser);
    }

    private static long parseProfileId(String subject) {
        long profileId;
        try {
            profileId = Long.parseLong(subject);
        } catch (NumberFormatException exception) {
            throw invalidToken();
        }
        if (profileId <= 0 || !Long.toString(profileId).equals(subject)) {
            throw invalidToken();
        }
        return profileId;
    }

    private static BadCredentialsException invalidToken() {
        return new BadCredentialsException("Invalid access token");
    }

    private record Signing(PrivateKey privateKey, JwtParser parser) {
    }
}
