package com.affiliatelink.security.jwt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Base64;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JwtKeyLoaderTest {

    @TempDir
    Path directory;

    @Test
    void loadsMatchingRsaKeysFromPemFiles() throws Exception {
        KeyPair expected = generateRsaKeyPair(2048);
        Path privateKey = writePemFile("private.pem", "PRIVATE KEY", expected.getPrivate().getEncoded());
        Path publicKey = writePemFile("public.pem", "PUBLIC KEY", expected.getPublic().getEncoded());
        JwtKeyLoader loader = createLoader(privateKey.toString(), publicKey.toString());

        KeyPair actual = loader.loadKeyPair();

        assertEquals(expected.getPrivate(), actual.getPrivate());
        assertEquals(expected.getPublic(), actual.getPublic());
    }

    @Test
    void rejectsKeysFromDifferentPairs() throws Exception {
        KeyPair signingKeys = generateRsaKeyPair(2048);
        KeyPair otherKeys = generateRsaKeyPair(2048);
        Path privateKey = writePemFile("private.pem", "PRIVATE KEY", signingKeys.getPrivate().getEncoded());
        Path publicKey = writePemFile("public.pem", "PUBLIC KEY", otherKeys.getPublic().getEncoded());
        JwtKeyLoader loader = createLoader(privateKey.toString(), publicKey.toString());

        IllegalStateException error = assertThrows(IllegalStateException.class, loader::loadKeyPair);
        assertEquals("JWT RSA private and public keys do not match", error.getMessage());
    }

    @Test
    void rejectsKeysSmallerThan2048Bits() throws Exception {
        KeyPair keys = generateRsaKeyPair(1024);
        Path privateKey = writePemFile("private.pem", "PRIVATE KEY", keys.getPrivate().getEncoded());
        Path publicKey = writePemFile("public.pem", "PUBLIC KEY", keys.getPublic().getEncoded());
        JwtKeyLoader loader = createLoader(privateKey.toString(), publicKey.toString());

        IllegalStateException error = assertThrows(IllegalStateException.class, loader::loadKeyPair);
        assertEquals("JWT RSA keys must be at least 2048 bits", error.getMessage());
    }

    @Test
    void rejectsMissingKeyPaths() {
        JwtKeyLoader loader = createLoader("", "");

        IllegalStateException error = assertThrows(IllegalStateException.class, loader::loadKeyPair);
        assertEquals("JWT RSA private and public key paths are required", error.getMessage());
    }

    private JwtKeyLoader createLoader(String privateKeyPath, String publicKeyPath) {
        JwtProperties properties = new JwtProperties(
                "affiliatelink", "affiliatelink-api", Duration.ofMinutes(5), privateKeyPath, publicKeyPath);
        return new JwtKeyLoader(properties);
    }

    private KeyPair generateRsaKeyPair(int keySize) throws NoSuchAlgorithmException {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(keySize);
        return generator.generateKeyPair();
    }

    private Path writePemFile(String name, String type, byte[] encodedKey) throws IOException {
        String encoded = Base64.getMimeEncoder(64, new byte[] {'\n'}).encodeToString(encodedKey);
        String pem = "-----BEGIN " + type + "-----\n" + encoded + "\n-----END " + type + "-----\n";
        return Files.writeString(directory.resolve(name), pem);
    }
}
