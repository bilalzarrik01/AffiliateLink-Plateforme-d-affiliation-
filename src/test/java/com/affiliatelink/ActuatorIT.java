package com.affiliatelink;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import tools.jackson.databind.ObjectMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "management.server.port=0",
        "app.security.admin.email=actuator-test@example.test",
        "app.security.admin.password=actuator-test-password"
})
@ActiveProfiles("test")
@Testcontainers
class ActuatorIT {

    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @TempDir
    static Path jwtKeys;

    @Autowired
    private ObjectMapper json;

    @LocalServerPort
    private int applicationPort;

    private final HttpClient http = HttpClient.newHttpClient();

    @LocalManagementPort
    private int managementPort;

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) throws Exception {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);

        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair keys = generator.generateKeyPair();
        Path privateKey = writePem("private.pem", "PRIVATE KEY", keys.getPrivate().getEncoded());
        Path publicKey = writePem("public.pem", "PUBLIC KEY", keys.getPublic().getEncoded());
        registry.add("app.security.jwt.private-key-path", privateKey::toString);
        registry.add("app.security.jwt.public-key-path", publicKey::toString);
    }

    @Test
    void healthProbesExposeOnlyStatus() throws Exception {
        for (String path : new String[] {"health", "health/liveness", "health/readiness"}) {
            HttpResponse<String> response = http.send(managementGet(path).build(), HttpResponse.BodyHandlers.ofString());
            assertThat(response.statusCode()).isEqualTo(200);
            var health = json.readTree(response.body());
            assertThat(health.get("status").asString()).isEqualTo("UP");
            assertThat(health.has("components")).isFalse();
            assertThat(health.has("details")).isFalse();
        }
    }

    @Test
    void infoAndMetricsRequireAdministratorAuthentication() throws Exception {
        for (String path : new String[] {"info", "metrics"}) {
            assertThat(http.send(managementGet(path).build(), HttpResponse.BodyHandlers.discarding()).statusCode())
                    .isEqualTo(401);
        }

        HttpRequest login = HttpRequest.newBuilder(URI.create("http://localhost:" + applicationPort + "/api/auth/login"))
                .header(HttpHeaders.CONTENT_TYPE, "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("""
                        {"email":"actuator-test@example.test","password":"actuator-test-password"}
                        """))
                .build();
        HttpResponse<String> loginResponse = http.send(login, HttpResponse.BodyHandlers.ofString());
        assertThat(loginResponse.statusCode()).isEqualTo(200);
        String authorization = "Bearer " + json.readTree(loginResponse.body()).get("accessToken").asString();

        HttpResponse<String> info = http.send(managementGet("info").header(HttpHeaders.AUTHORIZATION, authorization).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(info.statusCode()).isEqualTo(200);
        var app = json.readTree(info.body()).get("app");
        assertThat(app.get("name").asString()).isEqualTo("AffiliateLink");
        for (String field : new String[] {"description", "version", "contact", "developer"}) {
            assertThat(app.get(field).asString()).isNotBlank();
        }
        assertThat(app.get("version").asString()).doesNotContain("@");

        HttpResponse<String> metrics = http.send(managementGet("metrics").header(HttpHeaders.AUTHORIZATION, authorization).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(metrics.statusCode()).isEqualTo(200);
        assertThat(metrics.body()).contains("jvm.memory.used");
    }

    private HttpRequest.Builder managementGet(String path) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + managementPort + "/actuator/" + path)).GET();
    }

    private static Path writePem(String name, String type, byte[] encoded) throws Exception {
        String pem = "-----BEGIN " + type + "-----\n"
                + Base64.getMimeEncoder(64, new byte[] {'\n'}).encodeToString(encoded)
                + "\n-----END " + type + "-----\n";
        Path path = jwtKeys.resolve(name);
        Files.writeString(path, pem);
        return path;
    }
}
