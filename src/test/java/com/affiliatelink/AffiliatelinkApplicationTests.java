package com.affiliatelink;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.time.Duration;
import java.util.Base64;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.annotation.Transactional;

import com.affiliatelink.profile.AdvertiserRegistration;
import com.affiliatelink.profile.Niche;
import com.affiliatelink.profile.ProfileIdentity;
import com.affiliatelink.profile.ProfileIdentityApi;
import com.affiliatelink.profile.ProfileKind;
import com.affiliatelink.profile.PublisherRegistration;
import com.affiliatelink.profile.entity.ProfileStatus;
import com.affiliatelink.profile.service.ProfileService;
import com.affiliatelink.security.authorization.Role;
import com.affiliatelink.security.entity.Credentials;
import com.affiliatelink.security.jwt.JwtProperties;
import com.affiliatelink.security.repository.CredentialsRepository;
import com.jayway.jsonpath.JsonPath;

import io.jsonwebtoken.Jwts;

@ActiveProfiles("test")
@SpringBootTest(properties = {
		"spring.datasource.url=jdbc:h2:mem:affiliatelink-test;MODE=MySQL",
		"spring.datasource.username=sa",
		"spring.datasource.password=",
		"spring.jpa.hibernate.ddl-auto=create-drop",
		"spring.flyway.enabled=false"
})
@AutoConfigureMockMvc
class AffiliatelinkApplicationTests {

    private static final String TEST_PASSWORD = "integration-only login phrase";

    @TempDir
    static Path jwtKeys;

    @DynamicPropertySource
    static void configureJwtKeys(DynamicPropertyRegistry registry) throws IOException {
        KeyPair keys = Jwts.SIG.RS256.keyPair().build();
        Path privateKey = writePem("private.pem", "PRIVATE KEY", keys.getPrivate().getEncoded());
        Path publicKey = writePem("public.pem", "PUBLIC KEY", keys.getPublic().getEncoded());
        registry.add("app.security.jwt.private-key-path", privateKey::toString);
        registry.add("app.security.jwt.public-key-path", publicKey::toString);
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    ProfileIdentityApi identities;

    @Autowired
    ProfileService profiles;

    @Autowired
    CredentialsRepository credentials;

    @Autowired
    AuthenticationManager authenticationManager;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    JwtProperties jwtProperties;

	@Test
	void contextLoads() {
	}

    @Test
    void loadsJwtPropertiesFromApplicationConfiguration() {
        assertEquals("affiliatelink", jwtProperties.issuer());
        assertEquals("affiliatelink-api", jwtProperties.audience());
        assertEquals(Duration.ofMinutes(5), jwtProperties.accessTtl());
    }

    @Test
    @Transactional
    void loginTokenAllowsTheProfileOwnerAndIsRejectedAfterReactivation() throws Exception {
        String email = "bearer-login@example.test";
        Long profileId = registerAdvertiserWithCredentials(email);
        profiles.updateStatus(profileId, ProfileStatus.ACTIVE);

        String response = mvc.perform(post("/api/auth/login")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer ignored-on-public-login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"%s"}
                                """.formatted(email, TEST_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADVERTISER"))
                .andReturn().getResponse().getContentAsString();
        String bearer = "Bearer " + JsonPath.read(response, "$.accessToken");

        mvc.perform(get("/api/advertisers/{id}", profileId).header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk());
        mvc.perform(get("/api/advertisers").header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/advertisers/{id}", profileId))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));

        profiles.updateStatus(profileId, ProfileStatus.SUSPENDED);
        profiles.updateStatus(profileId, ProfileStatus.ACTIVE);
        mvc.perform(get("/api/advertisers/{id}", profileId).header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer error=\"invalid_token\""));
    }

    @Test
    @Transactional
    void resolvesAllProfileKindsAndPersistsCredentialsByProfileId() {
        Long advertiserId = identities.registerAdvertiser(new AdvertiserRegistration(
                "advertiser@example.test", "Example", "Tech", "https://example.test"));
        Long publisherId = identities.registerPublisher(new PublisherRegistration(
                "publisher@example.test", "Pat", "Example", Niche.TECH, null, "MA"));
        Long adminId = identities.provisionAdmin("admin@example.test");

        assertEquals(new ProfileIdentity(advertiserId, ProfileKind.ADVERTISER, false, 0),
                identities.findByEmail("advertiser@example.test").orElseThrow());
        assertEquals(new ProfileIdentity(publisherId, ProfileKind.PUBLISHER, false, 0),
                identities.findById(publisherId).orElseThrow());
        assertEquals(new ProfileIdentity(adminId, ProfileKind.ADMIN, false, 0),
                identities.lockById(adminId).orElseThrow());
        assertTrue(credentials.findById(publisherId).isEmpty());

        Credentials stored = credentials.saveAndFlush(new Credentials(advertiserId, "{test}encoded-placeholder"));
        assertEquals(stored.getPasswordHash(), credentials.findById(advertiserId).orElseThrow().getPasswordHash());
        for (ProfileKind kind : ProfileKind.values()) {
            assertEquals("ROLE_" + kind.name(), Role.fromProfileKind(kind).authority().getAuthority());
        }
    }

    @Test
    @Transactional
    void retainsTheNewSecurityVersionAfterReactivation() {
        Long id = identities.provisionAdmin("lifecycle@example.test");
        profiles.updateStatus(id, ProfileStatus.ACTIVE);
        assertEquals(new ProfileIdentity(id, ProfileKind.ADMIN, true, 0), identities.lockById(id).orElseThrow());

        profiles.updateStatus(id, ProfileStatus.SUSPENDED);
        assertEquals(new ProfileIdentity(id, ProfileKind.ADMIN, false, 1), identities.lockById(id).orElseThrow());

        profiles.updateStatus(id, ProfileStatus.ACTIVE);
        assertEquals(new ProfileIdentity(id, ProfileKind.ADMIN, true, 1), identities.lockById(id).orElseThrow());
    }

    @Test
    void rejectsIdentityLockWithoutTransaction() {
        assertThrows(IllegalTransactionStateException.class, () -> identities.lockById(1L));
    }

    @Test
    @Transactional
    void authenticatesActiveProfileAndErasesCredentialsFromResult() {
        String email = "active-login@example.test";
        Long profileId = registerAdvertiserWithCredentials(email);
        profiles.updateStatus(profileId, ProfileStatus.ACTIVE);

        Authentication request = UsernamePasswordAuthenticationToken.unauthenticated(email, TEST_PASSWORD);
        Authentication result = authenticationManager.authenticate(request);

        assertTrue(result.isAuthenticated());
        assertTrue(result.getAuthorities().contains(Role.ADVERTISER.authority()));
        assertNull(result.getCredentials());
        UserDetails user = assertInstanceOf(UserDetails.class, result.getPrincipal());
        assertNull(user.getPassword());
    }

    @Test
    @Transactional
    void rejectsWrongPasswordAndUnknownEmailAsBadCredentials() {
        String email = "wrong-password@example.test";
        Long profileId = registerAdvertiserWithCredentials(email);
        profiles.updateStatus(profileId, ProfileStatus.ACTIVE);

        Authentication wrongPassword = UsernamePasswordAuthenticationToken.unauthenticated(email, "wrong password");
        Authentication unknownEmail = UsernamePasswordAuthenticationToken.unauthenticated(
                "unknown@example.test", TEST_PASSWORD);

        assertThrows(BadCredentialsException.class, () -> authenticationManager.authenticate(wrongPassword));
        assertThrows(BadCredentialsException.class, () -> authenticationManager.authenticate(unknownEmail));
    }

    @Test
    @Transactional
    void rejectsPendingAndSuspendedProfilesEvenWithCorrectPassword() {
        String email = "inactive-login@example.test";
        Long profileId = registerAdvertiserWithCredentials(email);
        Authentication request = UsernamePasswordAuthenticationToken.unauthenticated(email, TEST_PASSWORD);

        assertThrows(DisabledException.class, () -> authenticationManager.authenticate(request));

        profiles.updateStatus(profileId, ProfileStatus.ACTIVE);
        profiles.updateStatus(profileId, ProfileStatus.SUSPENDED);

        assertThrows(DisabledException.class, () -> authenticationManager.authenticate(request));
    }

    private Long registerAdvertiserWithCredentials(String email) {
        AdvertiserRegistration registration = new AdvertiserRegistration(
                email, "Example", "Tech", "https://example.test");
        Long profileId = identities.registerAdvertiser(registration);
        String hash = passwordEncoder.encode(TEST_PASSWORD);
        credentials.saveAndFlush(new Credentials(profileId, hash));
        return profileId;
    }

    private static Path writePem(String file, String type, byte[] key) throws IOException {
        String encoded = Base64.getMimeEncoder(64, new byte[] {'\n'}).encodeToString(key);
        return Files.writeString(jwtKeys.resolve(file), "-----BEGIN " + type + "-----\n" + encoded
                + "\n-----END " + type + "-----\n");
    }
}
