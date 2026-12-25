package com.affiliatelink.security.jwt;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;

import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.converter.RsaKeyConverters;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
class JwtKeyLoader {

    private final JwtProperties jwtProperties;
    private final KeyPair productionKeys;

    JwtKeyLoader(JwtProperties jwtProperties) {
        this.jwtProperties = jwtProperties;
        this.productionKeys = null;
    }

    @Autowired
    JwtKeyLoader(JwtProperties jwtProperties, Environment environment) {
        this.jwtProperties = jwtProperties;
        this.productionKeys = environment.acceptsProfiles(Profiles.of("prod")) ? loadEnvironmentKeys() : null;
    }

    KeyPair loadKeyPair() {
        if (productionKeys != null) {
            return productionKeys;
        }
        String privateKeyPath = jwtProperties.privateKeyPath();
        String publicKeyPath = jwtProperties.publicKeyPath();
        if (!StringUtils.hasText(privateKeyPath) || !StringUtils.hasText(publicKeyPath)) {
            throw new IllegalStateException("JWT RSA private and public key paths are required");
        }

        try (InputStream privateKeyFile = Files.newInputStream(Path.of(privateKeyPath));
                InputStream publicKeyFile = Files.newInputStream(Path.of(publicKeyPath))) {
            return parseKeys(privateKeyFile, publicKeyFile);
        } catch (IOException | IllegalArgumentException exception) {
            throw new IllegalStateException("Unable to load JWT RSA key files", exception);
        }
    }

    private KeyPair loadEnvironmentKeys() {
        String privatePem = System.getenv("JWT_PRIVATE_KEY_PEM");
        String publicPem = System.getenv("JWT_PUBLIC_KEY_PEM");
        if (!StringUtils.hasText(privatePem) || !StringUtils.hasText(publicPem)) {
            throw new IllegalStateException("JWT_PRIVATE_KEY_PEM and JWT_PUBLIC_KEY_PEM are required in production");
        }

        try {
            return parseKeys(new ByteArrayInputStream(privatePem.getBytes(StandardCharsets.US_ASCII)),
                    new ByteArrayInputStream(publicPem.getBytes(StandardCharsets.US_ASCII)));
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException("Invalid JWT key material in production");
        }
    }

    private KeyPair parseKeys(InputStream privateKeyInput, InputStream publicKeyInput) {
        RSAPrivateKey privateKey = RsaKeyConverters.pkcs8().convert(privateKeyInput);
        RSAPublicKey publicKey = RsaKeyConverters.x509().convert(publicKeyInput);

        if (!(privateKey instanceof RSAPrivateCrtKey rsaPrivateKey) || publicKey == null) {
            throw new IllegalStateException("JWT signing keys must be a valid RSA key pair");
        }
        if (!rsaPrivateKey.getModulus().equals(publicKey.getModulus())
                || !rsaPrivateKey.getPublicExponent().equals(publicKey.getPublicExponent())) {
            throw new IllegalStateException("JWT RSA private and public keys do not match");
        }
        if (publicKey.getModulus().bitLength() < 2048) {
            throw new IllegalStateException("JWT RSA keys must be at least 2048 bits");
        }
        return new KeyPair(publicKey, privateKey);
    }
}
