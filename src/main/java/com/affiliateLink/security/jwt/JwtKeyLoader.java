package com.affiliatelink.security.jwt;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;

import org.springframework.security.converter.RsaKeyConverters;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
class JwtKeyLoader {

    private final JwtProperties jwtProperties;

    JwtKeyLoader(JwtProperties jwtProperties) {
        this.jwtProperties = jwtProperties;
    }

    KeyPair loadKeyPair() {
        String privateKeyPath = jwtProperties.privateKeyPath();
        String publicKeyPath = jwtProperties.publicKeyPath();
        if (!StringUtils.hasText(privateKeyPath) || !StringUtils.hasText(publicKeyPath)) {
            throw new IllegalStateException("JWT RSA private and public key paths are required");
        }

        try (InputStream privateKeyFile = Files.newInputStream(Path.of(privateKeyPath));
                InputStream publicKeyFile = Files.newInputStream(Path.of(publicKeyPath))) {
            RSAPrivateKey privateKey = RsaKeyConverters.pkcs8().convert(privateKeyFile);
            RSAPublicKey publicKey = RsaKeyConverters.x509().convert(publicKeyFile);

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
        } catch (IOException | IllegalArgumentException exception) {
            throw new IllegalStateException("Unable to load JWT RSA key files", exception);
        }
    }
}
