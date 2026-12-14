package com.affiliatelink.security.jwt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.security.KeyPair;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;

import com.affiliatelink.profile.ProfileIdentity;
import com.affiliatelink.profile.ProfileIdentityApi;
import com.affiliatelink.profile.ProfileKind;
import com.affiliatelink.security.authorization.Role;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.JwtBuilder;
import io.jsonwebtoken.Jwts;

class JwtTokenServiceTest {
    private static final KeyPair KEYS = Jwts.SIG.RS256.keyPair().build();
    private static final JwtProperties PROPERTIES = new JwtProperties(
            "affiliatelink", "affiliatelink-api", Duration.ofMinutes(5), "", "");

    private final JwtKeyLoader keyLoader = mock(JwtKeyLoader.class);
    private final ProfileIdentityApi profiles = mock(ProfileIdentityApi.class);
    private JwtTokenService tokens;

    @BeforeEach
    void setUp() {
        when(keyLoader.loadKeyPair()).thenReturn(KEYS);
        when(profiles.findById(9L)).thenReturn(Optional.of(new ProfileIdentity(9L, ProfileKind.ADVERTISER, true, 2)));
        tokens = new JwtTokenService(keyLoader, PROPERTIES, profiles);
    }

    @Test
    void issuesAndAuthenticatesAnRs256TokenWithTheExpectedClaims() {
        verifyNoInteractions(keyLoader);
        String accessToken = tokens.issueAccessToken(9L, Role.ADVERTISER, 2);

        Jws<Claims> signedToken = Jwts.parser().verifyWith(KEYS.getPublic()).build().parseSignedClaims(accessToken);
        Claims claims = signedToken.getPayload();
        assertEquals("RS256", signedToken.getHeader().getAlgorithm());
        assertEquals("9", claims.getSubject());
        assertEquals(PROPERTIES.issuer(), claims.getIssuer());
        assertEquals(Set.of(PROPERTIES.audience()), claims.getAudience());
        assertEquals("ADVERTISER", claims.get("role"));
        assertEquals(2L, ((Number) claims.get("securityVersion")).longValue());
        assertEquals(PROPERTIES.accessTtl(), Duration.between(
                claims.getIssuedAt().toInstant(), claims.getExpiration().toInstant()));
        assertFalse(claims.containsKey("email"));
        assertFalse(claims.containsKey("password"));
        assertFalse(claims.containsKey("passwordHash"));

        Authentication authentication = tokens.authenticate(accessToken);
        assertTrue(authentication.isAuthenticated());
        assertEquals("9", authentication.getName());
        assertEquals(List.of(Role.ADVERTISER.authority()), authentication.getAuthorities());
        verify(keyLoader).loadKeyPair();
    }

    @Test
    void rejectsTokensSignedByAnotherKeyOrWithAnotherAlgorithm() {
        KeyPair otherKeys = Jwts.SIG.RS256.keyPair().build();
        assertInvalid(validClaims().signWith(otherKeys.getPrivate(), Jwts.SIG.RS256).compact());
        assertInvalid(validClaims().signWith(KEYS.getPrivate(), Jwts.SIG.RS512).compact());
    }

    @Test
    void rejectsUnexpectedIssuerAudienceOrRole() {
        assertInvalid(sign(validClaims().issuer("other-issuer")));
        assertInvalid(sign(validClaims().audience().clear().add("other-api").and()));
        assertInvalid(sign(validClaims().claim("role", "ADMIN")));
    }

    @Test
    void rejectsExpiredTokensAndTokensWithoutExpiration() {
        assertInvalid(sign(validClaims().expiration(Date.from(Instant.now().minusSeconds(1)))));
        assertInvalid(sign(validClaims().expiration(null)));
    }

    @Test
    void rejectsTokensForSuspendedProfilesAndAfterReactivation() {
        String token = tokens.issueAccessToken(9L, Role.ADVERTISER, 2);
        when(profiles.findById(9L)).thenReturn(Optional.of(new ProfileIdentity(9L, ProfileKind.ADVERTISER, false, 3)));
        assertInvalid(token);
        when(profiles.findById(9L)).thenReturn(Optional.of(new ProfileIdentity(9L, ProfileKind.ADVERTISER, true, 3)));
        assertInvalid(token);
    }

    @Test
    void rejectsAnAccessTokenDurationBelowOneSecond() {
        JwtProperties invalid = new JwtProperties(PROPERTIES.issuer(), PROPERTIES.audience(),
                Duration.ofMillis(500), "", "");
        assertThrows(IllegalArgumentException.class, () -> new JwtTokenService(keyLoader, invalid, profiles));
    }

    private JwtBuilder validClaims() {
        return Jwts.builder()
                .subject("9")
                .issuer(PROPERTIES.issuer())
                .audience().add(PROPERTIES.audience()).and()
                .claim("role", "ADVERTISER")
                .claim("securityVersion", 2)
                .expiration(Date.from(Instant.now().plus(PROPERTIES.accessTtl())));
    }

    private String sign(JwtBuilder builder) {
        return builder.signWith(KEYS.getPrivate(), Jwts.SIG.RS256).compact();
    }

    private void assertInvalid(String token) {
        assertThrows(BadCredentialsException.class, () -> tokens.authenticate(token));
    }
}
