package com.affiliatelink.security.postback;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.affiliatelink.profile.ProfileIdentity;
import com.affiliatelink.profile.ProfileIdentityApi;
import com.affiliatelink.profile.ProfileKind;
import com.affiliatelink.security.jwt.JwtTokenService;

@Service
public class PostbackTokenService {
    public static final String WRITE_AUTHORITY = "SCOPE_postback:write";
    private static final Duration LIFETIME = Duration.ofDays(30);

    private final JwtTokenService tokens;
    private final ProfileIdentityApi profiles;
    private final JdbcTemplate jdbc;

    public PostbackTokenService(JwtTokenService tokens, ProfileIdentityApi profiles, JdbcTemplate jdbc) {
        this.tokens = tokens;
        this.profiles = profiles;
        this.jdbc = jdbc;
    }

    @Transactional
    public IssuedToken issue(Long advertiserId) {
        if (!isActiveAdvertiser(advertiserId)) {
            throw new AccessDeniedException("Only active advertisers can issue postback tokens");
        }
        UUID jti = UUID.randomUUID();
        Instant issuedAt = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Instant expiresAt = issuedAt.plus(LIFETIME);
        String token = tokens.issuePostbackToken(advertiserId, jti, issuedAt, expiresAt);
        jdbc.update("""
                INSERT INTO security_postback_tokens (jti, advertiser_id, expires_at)
                VALUES (?, ?, ?)
                """, jti.toString(), advertiserId, LocalDateTime.ofInstant(expiresAt, ZoneOffset.UTC));
        return new IssuedToken(jti, token, expiresAt);
    }

    @Transactional(readOnly = true)
    public Authentication authenticate(String token) {
        var identity = tokens.parsePostbackToken(token);
        Boolean usable = jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM security_postback_tokens
                    WHERE jti = ? AND advertiser_id = ? AND expires_at > ?
                )
                """, Boolean.class, identity.jti().toString(), identity.advertiserId(),
                LocalDateTime.now(ZoneOffset.UTC));
        if (!Boolean.TRUE.equals(usable) || !isActiveAdvertiser(identity.advertiserId())) {
            throw new BadCredentialsException("Invalid postback token");
        }
        return UsernamePasswordAuthenticationToken.authenticated(identity.advertiserId().toString(), null,
                List.of(new SimpleGrantedAuthority(WRITE_AUTHORITY)));
    }

    private boolean isActiveAdvertiser(Long profileId) {
        return profiles.findById(profileId)
                .filter(ProfileIdentity::active)
                .filter(profile -> profile.kind() == ProfileKind.ADVERTISER)
                .isPresent();
    }

    public record IssuedToken(UUID jti, String token, Instant expiresAt) {
    }
}
