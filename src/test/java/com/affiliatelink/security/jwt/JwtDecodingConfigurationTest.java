package com.affiliatelink.security.jwt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import com.affiliatelink.profile.ProfileIdentity;
import com.affiliatelink.profile.ProfileIdentityApi;
import com.affiliatelink.profile.ProfileKind;
import com.affiliatelink.security.authorization.Role;

class JwtDecodingConfigurationTest {

    private final JwtProperties properties = new JwtProperties(
            "affiliatelink", "affiliatelink-api", Duration.ofMinutes(5), "", "");

    private KeyPair signingKeys;
    private JwtEncoder encoder;
    private JwtDecoder decoder;

    @BeforeEach
    void setUp() throws Exception {
        signingKeys = generateKeys();
        JwtKeyLoader keyLoader = mock(JwtKeyLoader.class);
        when(keyLoader.loadKeyPair()).thenReturn(signingKeys);

        encoder = new JwtEncodingConfiguration().jwtEncoder(keyLoader);
        ProfileIdentityApi profiles = mock(ProfileIdentityApi.class);
        when(profiles.findById(9L)).thenReturn(Optional.of(new ProfileIdentity(9L, ProfileKind.ADVERTISER, true, 0)));
        decoder = new JwtDecodingConfiguration().jwtDecoder(keyLoader, properties, profiles);
    }

    @Test
    void acceptsAnAccessTokenIssuedByAffiliateLink() {
        JwtTokenService tokens = new JwtTokenService(encoder, properties);
        String accessToken = tokens.issueAccessToken(9L, Role.ADVERTISER, 0L);

        Jwt decoded = decoder.decode(accessToken);

        assertEquals("9", decoded.getSubject());
        assertEquals("ADVERTISER", decoded.getClaimAsString("role"));
    }

    @Test
    void rejectsATokenSignedWithAnotherKey() throws Exception {
        KeyPair otherKeys = generateKeys();
        JwtEncoder otherEncoder = encoderFor(otherKeys, SignatureAlgorithm.RS256);
        String token = encode(otherEncoder, validClaims().build());

        assertThrows(JwtException.class, () -> decoder.decode(token));
    }

    @Test
    void rejectsAnUnexpectedSignatureAlgorithm() {
        JwtEncoder otherEncoder = encoderFor(signingKeys, SignatureAlgorithm.RS512);
        String token = encode(otherEncoder, validClaims().build());

        assertThrows(JwtException.class, () -> decoder.decode(token));
    }

    @Test
    void rejectsAnUnexpectedIssuer() {
        String token = encode(encoder, validClaims().issuer("other-issuer").build());

        assertThrows(JwtValidationException.class, () -> decoder.decode(token));
    }

    @Test
    void rejectsAnUnexpectedAudience() {
        String token = encode(encoder, validClaims().audience(List.of("other-api")).build());

        assertThrows(JwtValidationException.class, () -> decoder.decode(token));
    }

    @Test
    void rejectsARoleThatDoesNotMatchTheProfile() {
        String token = encode(encoder, validClaims().claim("role", "ADMIN").build());

        assertThrows(JwtValidationException.class, () -> decoder.decode(token));
    }

    @Test
    void rejectsAnExpiredToken() {
        Instant now = Instant.now();
        JwtClaimsSet claims = validClaims()
                .issuedAt(now.minusSeconds(301))
                .expiresAt(now.minusSeconds(1))
                .build();
        String token = encode(encoder, claims);

        assertThrows(JwtValidationException.class, () -> decoder.decode(token));
    }

    @Test
    void rejectsATokenWithoutAnExpiration() {
        JwtClaimsSet.Builder claims = validClaims();
        claims.claims(values -> values.remove("exp"));
        String token = encode(encoder, claims.build());

        assertThrows(JwtValidationException.class, () -> decoder.decode(token));
    }

    private JwtClaimsSet.Builder validClaims() {
        Instant now = Instant.now();
        return JwtClaimsSet.builder()
                .subject("9")
                .issuer(properties.issuer())
                .audience(List.of(properties.audience()))
                .claim("role", "ADVERTISER")
                .claim("securityVersion", 0L)
                .issuedAt(now)
                .expiresAt(now.plus(properties.accessTtl()));
    }

    private KeyPair generateKeys() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        return generator.generateKeyPair();
    }

    private JwtEncoder encoderFor(KeyPair keys, SignatureAlgorithm algorithm) {
        RSAPublicKey publicKey = (RSAPublicKey) keys.getPublic();
        RSAPrivateKey privateKey = (RSAPrivateKey) keys.getPrivate();
        return NimbusJwtEncoder.withKeyPair(publicKey, privateKey).algorithm(algorithm).build();
    }

    private String encode(JwtEncoder jwtEncoder, JwtClaimsSet claims) {
        JwtEncoderParameters parameters = JwtEncoderParameters.from(claims);
        return jwtEncoder.encode(parameters).getTokenValue();
    }
}
