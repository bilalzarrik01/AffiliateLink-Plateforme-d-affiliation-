package com.affiliatelink.security.jwt;

import java.security.KeyPair;
import java.security.interfaces.RSAPublicKey;
import java.time.Duration;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtAudienceValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

import com.affiliatelink.profile.ProfileIdentityApi;

@Configuration(proxyBeanMethods = false)
class JwtDecodingConfiguration {

    @Bean
    @Lazy
    JwtDecoder jwtDecoder(JwtKeyLoader keyLoader, JwtProperties properties, ProfileIdentityApi profiles) {
        KeyPair keyPair = keyLoader.loadKeyPair();
        RSAPublicKey publicKey = (RSAPublicKey) keyPair.getPublic();
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(publicKey)
                .signatureAlgorithm(SignatureAlgorithm.RS256)
                .build();

        JwtTimestampValidator timestamps = new JwtTimestampValidator(Duration.ZERO);
        timestamps.setAllowEmptyExpiryClaim(false);
        JwtIssuerValidator issuer = new JwtIssuerValidator(properties.issuer());
        JwtAudienceValidator audience = new JwtAudienceValidator(properties.audience());
        OAuth2TokenValidator<Jwt> claims = JwtValidators.createDefaultWithValidators(timestamps, issuer, audience);
        JwtProfileValidator profile = new JwtProfileValidator(profiles);
        decoder.setJwtValidator(jwt -> {
            OAuth2TokenValidatorResult result = claims.validate(jwt);
            if (result.hasErrors()) {
                return result;
            }
            return profile.validate(jwt);
        });

        return decoder;
    }
}
