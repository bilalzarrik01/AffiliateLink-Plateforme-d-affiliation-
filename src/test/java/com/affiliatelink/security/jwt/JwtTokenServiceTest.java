package com.affiliatelink.security.jwt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import com.affiliatelink.security.authorization.Role;

class JwtTokenServiceTest {

    @Test
    void issuesSignedAccessTokenWithExpectedClaimsAndFiveMinuteLifetime() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair keys = generator.generateKeyPair();
        RSAPublicKey publicKey = (RSAPublicKey) keys.getPublic();
        RSAPrivateKey privateKey = (RSAPrivateKey) keys.getPrivate();
        JwtEncoder encoder = NimbusJwtEncoder.withKeyPair(publicKey, privateKey).build();
        JwtProperties properties = jwtProperties(Duration.ofMinutes(5));
        JwtTokenService service = new JwtTokenService(encoder, properties);

        String accessToken = service.issueAccessToken(9L, Role.ADVERTISER, 2L);

        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(publicKey).build();
        Jwt token = decoder.decode(accessToken);
        assertEquals("RS256", token.getHeaders().get("alg"));
        assertEquals("9", token.getSubject());
        assertEquals("affiliatelink", token.getClaimAsString("iss"));
        assertEquals(List.of("affiliatelink-api"), token.getAudience());
        assertEquals("ADVERTISER", token.getClaimAsString("role"));
        Number securityVersion = token.getClaim("securityVersion");
        assertEquals(2L, securityVersion.longValue());
        assertEquals(Duration.ofMinutes(5), Duration.between(token.getIssuedAt(), token.getExpiresAt()));
        assertFalse(token.hasClaim("email"));
        assertFalse(token.hasClaim("password"));
        assertFalse(token.hasClaim("passwordHash"));
    }

    @Test
    void rejectsAnAccessTokenDurationBelowOneSecond() {
        JwtEncoder encoder = mock(JwtEncoder.class);
        JwtProperties properties = jwtProperties(Duration.ofMillis(500));

        assertThrows(IllegalArgumentException.class, () -> new JwtTokenService(encoder, properties));
    }

    private JwtProperties jwtProperties(Duration accessTtl) {
        return new JwtProperties("affiliatelink", "affiliatelink-api", accessTtl, "", "");
    }
}
