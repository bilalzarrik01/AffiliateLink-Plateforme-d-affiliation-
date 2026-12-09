package com.affiliatelink.security.jwt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

class JwtEncodingConfigurationTest {

    @Test
    void loadsKeysOnDemandAndSignsWithRs256() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair signingKeys = generator.generateKeyPair();
        KeyPair otherKeys = generator.generateKeyPair();
        JwtKeyLoader keyLoader = mock(JwtKeyLoader.class);
        when(keyLoader.loadKeyPair()).thenReturn(signingKeys);

        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.register(JwtEncodingConfiguration.class);
            context.registerBean(JwtKeyLoader.class, () -> keyLoader);
            context.refresh();
            verifyNoInteractions(keyLoader);

            JwtEncoder encoder = context.getBean(JwtEncoder.class);
            Instant now = Instant.now();
            JwtClaimsSet claims = JwtClaimsSet.builder()
                    .subject("9")
                    .issuedAt(now)
                    .expiresAt(now.plusSeconds(300))
                    .build();
            Jwt token = encoder.encode(JwtEncoderParameters.from(claims));

            verify(keyLoader).loadKeyPair();
            NimbusJwtDecoder decoder = decoderFor(signingKeys);
            Jwt decoded = decoder.decode(token.getTokenValue());
            assertEquals("9", decoded.getSubject());
            assertEquals("RS256", decoded.getHeaders().get("alg"));

            NimbusJwtDecoder otherDecoder = decoderFor(otherKeys);
            assertThrows(JwtException.class, () -> otherDecoder.decode(token.getTokenValue()));
        }
    }

    private NimbusJwtDecoder decoderFor(KeyPair keyPair) {
        RSAPublicKey publicKey = (RSAPublicKey) keyPair.getPublic();
        return NimbusJwtDecoder.withPublicKey(publicKey)
                .signatureAlgorithm(SignatureAlgorithm.RS256)
                .build();
    }
}
