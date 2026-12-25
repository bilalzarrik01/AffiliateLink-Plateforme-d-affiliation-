package com.affiliatelink;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.affiliatelink.affiliate.entity.Click;
import com.affiliatelink.affiliate.entity.Commission;
import com.affiliatelink.affiliate.dto.ConversionRequest;
import com.affiliatelink.affiliate.entity.ConversionType;
import com.affiliatelink.affiliate.entity.Participation;
import com.affiliatelink.affiliate.repository.ClickRepository;
import com.affiliatelink.affiliate.repository.CommissionRepository;
import com.affiliatelink.affiliate.repository.ParticipationRepository;
import com.affiliatelink.affiliate.service.ConversionService;
import com.affiliatelink.common.BudgetEpuise;
import com.affiliatelink.offer.entity.CampaignStatus;
import com.affiliatelink.offer.entity.PayoutModel;
import com.affiliatelink.profile.ProfileSuspended;
import com.affiliatelink.security.repository.CredentialsRepository;

@ActiveProfiles("test")
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@RecordApplicationEvents
class AffiliateLinkE2EIT {

    private static final String ADVERTISER_REGISTRATION = "/api/auth/register/advertiser";
    private static final String PUBLISHER_REGISTRATION = "/api/auth/register/publisher";
    private static final String LOGIN = "/api/auth/login";
    private static final String POSTBACK = "/api/v1/postbacks";
    private static final String TEST_PASSWORD = "integration-test-only phrase";
    private static final String ADMIN_EMAIL = "bootstrap-admin@example.test";
    private static final String ADMIN_PASSWORD = "integration-only admin phrase";

    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @TempDir
    static Path jwtKeys;

    @Autowired
    private MeterRegistry meters;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ParticipationRepository participations;

    @Autowired
    private ConversionService conversionService;

    @Autowired
    private ClickRepository clicks;

    @Autowired
    private CommissionRepository commissions;

    @Autowired
    private ApplicationEvents applicationEvents;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    @Qualifier("adminBootstrap")
    private ApplicationRunner adminBootstrap;

    @MockitoSpyBean
    private CredentialsRepository credentials;

    @DynamicPropertySource
    static void configureDataSource(DynamicPropertyRegistry registry) throws Exception {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.docker.compose.enabled", () -> "false");
        registry.add("app.security.admin.email", () -> ADMIN_EMAIL);
        registry.add("app.security.admin.password", () -> ADMIN_PASSWORD);
        registry.add("app.affiliate.postback.requests-per-minute", () -> 5);
        registry.add("app.affiliate.ip-hash-secret", () -> "integration-only-ip-hash-secret-32-bytes");

        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair keys = generator.generateKeyPair();
        Path privateKey = writePem("private.pem", "PRIVATE KEY", keys.getPrivate().getEncoded());
        Path publicKey = writePem("public.pem", "PUBLIC KEY", keys.getPublic().getEncoded());
        registry.add("app.security.jwt.private-key-path", privateKey::toString);
        registry.add("app.security.jwt.public-key-path", publicKey::toString);
    }

    @Test
    void advertiserRegistrationReturnsPendingProfileThatCanBeLookedUp() throws Exception {
        // Given
        String email = uniqueEmail();

        // When
        MvcResult registration = mockMvc.perform(post(ADVERTISER_REGISTRATION)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(advertiserJson(email)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.profileId").isNumber())
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andReturn();
        long advertiserId = responseProfileId(registration);
        assertEncodedPassword(advertiserId);

        // Then
        mockMvc.perform(get("/api/advertisers/{id}", advertiserId).with(user("admin-test").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(advertiserId))
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.companyName").value("E2E Company"))
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void duplicateAdvertiserRegistrationReturnsConflictAndStoresOneProfile() throws Exception {
        // Given
        String email = uniqueEmail();
        mockMvc.perform(post(ADVERTISER_REGISTRATION)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(advertiserJson(email)))
                .andExpect(status().isCreated());

        // When / Then
        mockMvc.perform(post(ADVERTISER_REGISTRATION)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(advertiserJson(email.toUpperCase(java.util.Locale.ROOT))))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(409));

        Integer count = jdbcTemplate.queryForObject(
                "select count(*) from profile_profiles where email = ?", Integer.class, email);
        assertThat(count).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("""
                select count(*) from security_credentials c
                join profile_profiles p on p.id = c.profile_id where p.email = ?
                """, Integer.class, email)).isEqualTo(1);
    }

    @Test
    void activatingASecondCampaignPausesTheFirstCampaignForItsOffer() throws Exception {
        // Given
        long advertiserId = createActiveAdvertiser();
        long offerId = createOffer(advertiserId, "Successive campaign offer", "TECH", "successive");
        long firstCampaignId = createCampaign(advertiserId, offerId, "First campaign");
        long secondCampaignId = createCampaign(advertiserId, offerId, "Second campaign");

        // When
        mockMvc.perform(patch("/api/campaigns/{id}/activate", firstCampaignId).with(user(Long.toString(advertiserId)).roles("ADVERTISER")))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/campaigns/{id}/activate", secondCampaignId).with(user(Long.toString(advertiserId)).roles("ADVERTISER")))
                .andExpect(status().isOk());

        // Then
        assertThat(campaignStatus(secondCampaignId)).isEqualTo(CampaignStatus.ACTIVE);
        assertThat(campaignStatus(firstCampaignId)).isEqualTo(CampaignStatus.PAUSED);
    }

    @Test
    void offerSearchReturnsRequestedPageInSortedOrder() throws Exception {
        // Given
        long advertiserId = createActiveAdvertiser();
        createOffer(advertiserId, "Zebra E2E offer", "TECH", "zebra");
        createOffer(advertiserId, "Alpha E2E offer", "FOOD", "alpha");
        createOffer(advertiserId, "Middle E2E offer", "TRAVEL", "middle");

        // When / Then
        mockMvc.perform(get("/api/offres").with(user("advertiser-test").roles("ADVERTISER"))
                        .param("advertiserId", Long.toString(advertiserId))
                        .param("page", "0")
                        .param("size", "2")
                        .param("sort", "title,asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].title").value("Alpha E2E offer"))
                .andExpect(jsonPath("$.content[1].title").value("Middle E2E offer"))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.number").value(0))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.sort.sorted").value(true));

        mockMvc.perform(get("/api/offres").with(user("advertiser-test").roles("ADVERTISER"))
                        .param("advertiserId", Long.toString(advertiserId))
                        .param("page", "1")
                        .param("size", "2")
                        .param("sort", "title,asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].title").value("Zebra E2E offer"))
                .andExpect(jsonPath("$.number").value(1))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(3));
    }

    @Test
    void suspendingAdvertiserPublishesEventAndPausesAllItsActiveCampaigns() throws Exception {
        // Given
        long advertiserId = createActiveAdvertiser();
        long firstOfferId = createOffer(advertiserId, "Suspension offer one", "TECH", "suspend-one");
        long secondOfferId = createOffer(advertiserId, "Suspension offer two", "FOOD", "suspend-two");
        long firstCampaignId = createCampaign(advertiserId, firstOfferId, "Suspension campaign one");
        long secondCampaignId = createCampaign(advertiserId, secondOfferId, "Suspension campaign two");
        long publisherId = registerPublisher(uniqueEmail());
        setProfileStatus(publisherId, "ACTIVE");
        Participation firstParticipation = participations.save(
                new Participation(publisherId, firstCampaignId, UUID.randomUUID().toString()));
        Participation secondParticipation = participations.save(
                new Participation(publisherId, secondCampaignId, UUID.randomUUID().toString()));
        mockMvc.perform(patch("/api/campaigns/{id}/activate", firstCampaignId).with(user(Long.toString(advertiserId)).roles("ADVERTISER")))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/campaigns/{id}/activate", secondCampaignId).with(user(Long.toString(advertiserId)).roles("ADVERTISER")))
                .andExpect(status().isOk());

        // When
        mockMvc.perform(patch("/api/admin/profiles/{id}/status", advertiserId).with(user("admin-test").roles("ADMIN")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SUSPENDED\"}"))
                .andExpect(status().isNoContent());

        // Then
        assertThat(applicationEvents.stream(ProfileSuspended.class)
                .anyMatch(event -> event.profileId().equals(advertiserId))).isTrue();
        awaitCampaignStatus(firstCampaignId, CampaignStatus.PAUSED);
        awaitCampaignStatus(secondCampaignId, CampaignStatus.PAUSED);
        awaitParticipationInactive(firstParticipation.getTrackingCode());
        awaitParticipationInactive(secondParticipation.getTrackingCode());
        mockMvc.perform(get("/r/{code}", firstParticipation.getTrackingCode())).andExpect(status().isNotFound());
        mockMvc.perform(get("/r/{code}", secondParticipation.getTrackingCode())).andExpect(status().isNotFound());
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM affiliate_participations WHERE id IN (?, ?) AND active = FALSE
                """, Integer.class, firstParticipation.getId(), secondParticipation.getId())).isEqualTo(2);
    }

    @Test
    void pausingAndEndingCampaignsDeactivateLinksWithoutDeletingCommissionHistory() throws Exception {
        long advertiserId = createActiveAdvertiser();
        long firstOfferId = createOffer(advertiserId, "Paused history offer", "TECH", "paused-history");
        long secondOfferId = createOffer(advertiserId, "Ended history offer", "FOOD", "ended-history");
        long pausedCampaignId = createCampaign(advertiserId, firstOfferId, "Paused history campaign");
        long endedCampaignId = createCampaign(advertiserId, secondOfferId, "Ended history campaign");
        mockMvc.perform(patch("/api/campaigns/{id}/activate", pausedCampaignId)
                        .with(user(Long.toString(advertiserId)).roles("ADVERTISER")))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/campaigns/{id}/activate", endedCampaignId)
                        .with(user(Long.toString(advertiserId)).roles("ADVERTISER")))
                .andExpect(status().isOk());

        String publisherEmail = uniqueEmail();
        long publisherId = registerPublisher(publisherEmail);
        setProfileStatus(publisherId, "ACTIVE");
        Participation pausedParticipation = participations.save(new Participation(
                publisherId, pausedCampaignId, UUID.randomUUID().toString()));
        Participation endedParticipation = participations.save(new Participation(
                publisherId, endedCampaignId, UUID.randomUUID().toString()));
        Click pausedClick = clicks.save(new Click(pausedParticipation, "4".repeat(64), Instant.now(), true));
        Click endedClick = clicks.save(new Click(endedParticipation, "5".repeat(64), Instant.now(), true));
        commissions.save(Commission.forClick(pausedCampaignId, pausedClick, new BigDecimal("7.50")));
        commissions.save(Commission.forClick(endedCampaignId, endedClick, new BigDecimal("12.50")));

        mockMvc.perform(patch("/api/campaigns/{id}/pause", pausedCampaignId)
                        .with(user(Long.toString(advertiserId)).roles("ADVERTISER")))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/campaigns/{id}/end", endedCampaignId)
                        .with(user(Long.toString(advertiserId)).roles("ADVERTISER")))
                .andExpect(status().isOk());

        awaitParticipationInactive(pausedParticipation.getTrackingCode());
        awaitParticipationInactive(endedParticipation.getTrackingCode());
        mockMvc.perform(get("/r/{code}", pausedParticipation.getTrackingCode())).andExpect(status().isNotFound());
        mockMvc.perform(get("/r/{code}", endedParticipation.getTrackingCode())).andExpect(status().isNotFound());
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM affiliate_commissions WHERE campaign_id IN (?, ?)",
                Integer.class, pausedCampaignId, endedCampaignId)).isEqualTo(2);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(amount), 0) FROM affiliate_commissions WHERE campaign_id IN (?, ?)",
                BigDecimal.class, pausedCampaignId, endedCampaignId)).isEqualByComparingTo("20.00");
        mockMvc.perform(get("/api/publishers/me/dashboard")
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(publisherEmail)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].pendingEarnings").value(12.5))
                .andExpect(jsonPath("$.content[1].pendingEarnings").value(7.5));
    }

    @Test
    void exhaustedBudgetPausesCampaignAndDisablesTrackingWithoutAdditionalCommissions() throws Exception {
        long advertiserId = createActiveAdvertiser();
        long offerId = createOffer(advertiserId, "Exhaustion offer", "TECH", "exhaustion");
        long campaignId = createCampaign(advertiserId, offerId, "Exhaustion campaign",
                PayoutModel.CPC, "2.50", "2.50");
        mockMvc.perform(patch("/api/campaigns/{id}/activate", campaignId)
                        .with(user(Long.toString(advertiserId)).roles("ADVERTISER")))
                .andExpect(status().isOk());
        long publisherId = registerPublisher(uniqueEmail());
        setProfileStatus(publisherId, "ACTIVE");
        Participation participation = participations.save(new Participation(
                publisherId, campaignId, UUID.randomUUID().toString()));

        mockMvc.perform(get("/r/{code}", participation.getTrackingCode())
                        .with(request -> {
                            request.setRemoteAddr("192.0.2.42");
                            return request;
                        }))
                .andExpect(status().isFound());
        awaitCampaignStatus(campaignId, CampaignStatus.PAUSED);
        awaitParticipationInactive(participation.getTrackingCode());
        assertThat(applicationEvents.stream(BudgetEpuise.class)
                .anyMatch(event -> event.campaignId().equals(campaignId))).isTrue();

        mockMvc.perform(get("/r/{code}", participation.getTrackingCode())).andExpect(status().isNotFound());
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM affiliate_clicks k
                JOIN affiliate_participations p ON p.id = k.participation_id
                WHERE p.campaign_id = ?
                """, Integer.class, campaignId)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM affiliate_commissions WHERE campaign_id = ?",
                Integer.class, campaignId)).isEqualTo(1);
    }

    @Test
    void publisherRegistrationCreatesPendingPublisherWithAnEncodedPassword() throws Exception {
        String email = uniqueEmail();
        long id = responseProfileId(mockMvc.perform(post(PUBLISHER_REGISTRATION)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"profile":{"email":"%s","firstName":"Sam","lastName":"Example","niche":"TECH",
                                "country":"MA"},"password":"%s"}
                                """.formatted(email, TEST_PASSWORD)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andReturn());

        assertThat(jdbcTemplate.queryForObject("""
                select p.status from profile_profiles p join profile_publishers publisher on p.id = publisher.id
                where p.id = ?
                """, String.class, id)).isEqualTo("PENDING");
        assertEncodedPassword(id);
    }

    @Test
    void invalidPayloadsReturnGenericProblemDetailsWithoutStoringAProfile() throws Exception {
        String email = uniqueEmail();
        mockMvc.perform(post(ADVERTISER_REGISTRATION)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(advertiserJson(email).replace(TEST_PASSWORD, "short")))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Request validation failed"));
        mockMvc.perform(post(PUBLISHER_REGISTRATION)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Request validation failed"));

        assertThat(jdbcTemplate.queryForObject("select count(*) from profile_profiles where email = ?",
                Integer.class, email)).isZero();
    }

    @Test
    void rollsBackProfileWhenCredentialWriteFails() {
        String email = uniqueEmail();
        doThrow(new DataIntegrityViolationException("Test credential write failure"))
                .when(credentials).saveAndFlush(any());

        assertThatThrownBy(() -> mockMvc.perform(post(ADVERTISER_REGISTRATION)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(advertiserJson(email))))
                .hasRootCauseInstanceOf(DataIntegrityViolationException.class);

        assertThat(jdbcTemplate.queryForObject("select count(*) from profile_profiles where email = ?",
                Integer.class, email)).isZero();
    }

    @Test
    void rejectsAdminRegistrationAndLegacyCreationAndProtectsExistingReads() throws Exception {
        String email = uniqueEmail();
        for (String path : List.of("/api/auth/register/admin", "/api/advertisers", "/api/publishers")) {
            mockMvc.perform(post(path)
                            .with(user("admin-test").roles("ADMIN")).with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(advertiserJson(email)))
                    .andExpect(status().isForbidden());
        }
        mockMvc.perform(post("/api/auth/register/admin")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(advertiserJson(email)))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/offres"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        assertThat(jdbcTemplate.queryForObject("select count(*) from profile_profiles where email = ?",
                Integer.class, email)).isZero();
    }

    @Test
    void loginIssuesAnAccessTokenThatProtectsApiRoutesAndStopsWorkingAfterSuspension() throws Exception {
        String email = uniqueEmail();
        long profileId = registerAdvertiser(email);
        setProfileStatus(profileId, "ACTIVE");

        MvcResult result = login(email, TEST_PASSWORD)
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.profileId").value(profileId))
                .andExpect(jsonPath("$.role").value("ADVERTISER"))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andReturn();

        assertThat(result.getRequest().getSession(false)).isNull();
        String accessToken = JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
        String bearer = "Bearer " + accessToken;
        mockMvc.perform(get("/api/offres").header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/advertisers/{id}", profileId).header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/advertisers").header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        long otherAdvertiser = createActiveAdvertiser();
        long otherOffer = createOffer(otherAdvertiser, "Other advertiser offer", "TECH", "other");
        long otherCampaign = createCampaign(otherAdvertiser, otherOffer, "Other advertiser campaign");
        mockMvc.perform(patch("/api/campaigns/{id}/activate", otherCampaign).header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
        assertThat(campaignStatus(otherCampaign)).isEqualTo(CampaignStatus.DRAFT);

        setProfileStatus(profileId, "SUSPENDED");
        mockMvc.perform(get("/api/offres").header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isUnauthorized());
        setProfileStatus(profileId, "ACTIVE");
        mockMvc.perform(get("/api/offres").header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void bootstrapsAdminOnceAndAllowsTheAdminToReadTheDirectory() throws Exception {
        MvcResult result = login(ADMIN_EMAIL, ADMIN_PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"))
                .andReturn();
        long adminId = responseProfileId(result);
        String originalHash = credentials.findById(adminId).orElseThrow().getPasswordHash();
        assertThat(originalHash.startsWith("{argon2id}$argon2id$")).isTrue();
        assertThat(passwordEncoder.matches(ADMIN_PASSWORD, originalHash)).isTrue();

        adminBootstrap.run(new DefaultApplicationArguments());
        String hashAfterRestart = credentials.findById(adminId).orElseThrow().getPasswordHash();
        assertThat(originalHash.equals(hashAfterRestart)).isTrue();

        String token = JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
        mockMvc.perform(get("/api/advertisers").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test
    void loginReturnsTheSameUnauthorizedResponseForAllCredentialFailures() throws Exception {
        String email = uniqueEmail();
        long profileId = registerAdvertiser(email);
        assertLoginRejected(email, TEST_PASSWORD);

        setProfileStatus(profileId, "ACTIVE");
        assertLoginRejected(email, "wrong password");
        assertLoginRejected(uniqueEmail(), TEST_PASSWORD);

        setProfileStatus(profileId, "SUSPENDED");
        assertLoginRejected(email, TEST_PASSWORD);
    }

    @Test
    void loginRejectsInvalidInputAndMalformedJson() throws Exception {
        login("invalid-email", TEST_PASSWORD)
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Request validation failed"));

        mockMvc.perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Request validation failed"));
    }

    @Test
    void advertiserDeclaresSaleAndReplaysItWithoutCreatingAnotherConversion() throws Exception {
        String email = uniqueEmail();
        long advertiserId = registerAdvertiser(email);
        setProfileStatus(advertiserId, "ACTIVE");
        String bearer = postbackBearer(email);
        UUID clickId = createPostbackClick(advertiserId, PayoutModel.CPA_FIXED, Instant.now());
        String body = conversionJson(clickId, "CMD-1001", "SALE");

        var accepted = meters.timer("affiliate.postbacks", "resultat", "accepte", "raison", "AUCUNE");
        var duplicates = meters.timer("affiliate.postbacks", "resultat", "doublon", "raison", "AUCUNE");
        var commissionsCreated = meters.counter("affiliate.commissions", "modele", "CPA");
        long acceptedBefore = accepted.count();
        long duplicatesBefore = duplicates.count();
        double commissionsBefore = commissionsCreated.count();

        MvcResult created = mockMvc.perform(postback(body).header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.clickId").value(clickId.toString()))
                .andExpect(jsonPath("$.advertiserId").value(advertiserId))
                .andExpect(jsonPath("$.orderNumber").value("CMD-1001"))
                .andExpect(jsonPath("$.type").value("SALE"))
                .andReturn();

        mockMvc.perform(postback(body).header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk())
                .andExpect(content().json(created.getResponse().getContentAsString()));

        assertThat(accepted.count()).isEqualTo(acceptedBefore + 1);
        assertThat(duplicates.count()).isEqualTo(duplicatesBefore + 1);
        assertThat(commissionsCreated.count()).isEqualTo(commissionsBefore + 1);

        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM affiliate_conversions WHERE advertiser_id = ? AND order_id = ?
                """, Integer.class, advertiserId, "CMD-1001")).isEqualTo(1);

        long commissionId = jdbcTemplate.queryForObject("""
                SELECT id FROM affiliate_commissions WHERE conversion_id = ? AND amount = 2.50 AND status = 'EN_ATTENTE'
                """, Long.class, responseId(created));

        mockMvc.perform(patch("/api/commissions/{id}/status", commissionId)
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(email))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"REFUSEE","reason":"Duplicate purchase"}
                                """))
                .andExpect(status().isNoContent());
        assertThat(jdbcTemplate.queryForObject("SELECT refusal_reason FROM affiliate_commissions WHERE id = ?",
                String.class, commissionId)).isEqualTo("Duplicate purchase");

        assertPostbackProblem(conversionJson(clickId, "CMD-1001", "REGISTRATION"), bearer, 409);
    }

    @Test
    void commissionDecisionsEnforceOwnershipReasonsTerminalStatesAndBudgetRestoration() throws Exception {
        String ownerEmail = uniqueEmail();
        long ownerId = registerAdvertiser(ownerEmail);
        setProfileStatus(ownerId, "ACTIVE");
        String ownerToken = bearerToken(ownerEmail);
        String otherAdvertiserEmail = uniqueEmail();
        long otherAdvertiserId = registerAdvertiser(otherAdvertiserEmail);
        setProfileStatus(otherAdvertiserId, "ACTIVE");
        String otherAdvertiserToken = bearerToken(otherAdvertiserEmail);
        String postbackToken = postbackBearer(ownerEmail);
        long refusedCommission = createConversionCommission(ownerId, postbackToken, "REFUSED-" + UUID.randomUUID());
        long campaignId = campaignIdForCommission(refusedCommission);

        assertThat(reservedAmount(campaignId)).isEqualByComparingTo("2.50");
        mockMvc.perform(patch("/api/commissions/{id}/status", refusedCommission)
                        .header(HttpHeaders.AUTHORIZATION, otherAdvertiserToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"REFUSEE","reason":"Not the owner"}
                                """))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/commissions/{id}/status", refusedCommission)
                        .header(HttpHeaders.AUTHORIZATION, ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"REFUSEE","reason":" "}
                                """))
                .andExpect(status().isBadRequest());
        assertThat(commissionStatus(refusedCommission)).isEqualTo("EN_ATTENTE");

        mockMvc.perform(patch("/api/commissions/{id}/status", refusedCommission)
                        .header(HttpHeaders.AUTHORIZATION, ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"REFUSEE","reason":"Duplicate purchase"}
                                """))
                .andExpect(status().isNoContent());
        assertThat(commissionStatus(refusedCommission)).isEqualTo("REFUSEE");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT refusal_reason FROM affiliate_commissions WHERE id = ?", String.class, refusedCommission))
                .isEqualTo("Duplicate purchase");
        assertThat(reservedAmount(campaignId)).isEqualByComparingTo("0.00");

        mockMvc.perform(patch("/api/commissions/{id}/status", refusedCommission)
                        .header(HttpHeaders.AUTHORIZATION, ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"VALIDEE"}
                                """))
                .andExpect(status().isConflict());
        assertThat(commissionStatus(refusedCommission)).isEqualTo("REFUSEE");

        long validatedCommission = createConversionCommission(
                ownerId, postbackToken, "VALIDATED-" + UUID.randomUUID());
        mockMvc.perform(patch("/api/commissions/{id}/status", validatedCommission)
                        .header(HttpHeaders.AUTHORIZATION, ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"VALIDEE"}
                                """))
                .andExpect(status().isNoContent());
        assertThat(commissionStatus(validatedCommission)).isEqualTo("VALIDEE");
        assertThat(reservedAmount(campaignIdForCommission(validatedCommission))).isEqualByComparingTo("2.50");
        mockMvc.perform(patch("/api/commissions/{id}/status", validatedCommission)
                        .header(HttpHeaders.AUTHORIZATION, ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"REFUSEE","reason":"Too late"}
                                """))
                .andExpect(status().isConflict());
    }

    @Test
    void concurrentCommissionDecisionsAreAtomic() throws Exception {
        String email = uniqueEmail();
        long advertiserId = registerAdvertiser(email);
        setProfileStatus(advertiserId, "ACTIVE");
        String token = bearerToken(email);
        long commissionId = createConversionCommission(
                advertiserId, postbackBearer(email), "RACE-" + UUID.randomUUID());
        long campaignId = campaignIdForCommission(commissionId);
        ExecutorService threads = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            var approve = threads.submit(() -> decideConcurrently(
                    ready, start, commissionId, token, """
                            {"status":"VALIDEE"}
                            """));
            var refuse = threads.submit(() -> decideConcurrently(
                    ready, start, commissionId, token, """
                            {"status":"REFUSEE","reason":"Concurrent decision"}
                            """));
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            assertThat(List.of(approve.get(10, TimeUnit.SECONDS), refuse.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(204, 409);
        } finally {
            threads.shutdownNow();
        }

        String finalStatus = commissionStatus(commissionId);
        assertThat(finalStatus).isIn("VALIDEE", "REFUSEE");
        assertThat(reservedAmount(campaignId)).isEqualByComparingTo(
                finalStatus.equals("VALIDEE") ? "2.50" : "0.00");
    }

    @Test
    void dashboardsAggregateAndPaginateMetricsForTheirOwners() throws Exception {
        DashboardFixture fixture = createDashboardFixture();
        long firstCommission = declareSaleCommission(
                fixture.postbackToken(), fixture.billableClickIds().get(0), "DASH-1");
        long secondCommission = declareSaleCommission(
                fixture.postbackToken(), fixture.billableClickIds().get(1), "DASH-2");
        for (long commissionId : List.of(firstCommission, secondCommission)) {
            mockMvc.perform(patch("/api/commissions/{id}/status", commissionId)
                            .header(HttpHeaders.AUTHORIZATION, fixture.advertiserToken())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"status":"VALIDEE"}
                                    """))
                    .andExpect(status().isNoContent());
        }

        mockMvc.perform(get("/api/publishers/me/dashboard")
                        .header(HttpHeaders.AUTHORIZATION, fixture.publisherToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].participationId").value(fixture.participationId()))
                .andExpect(jsonPath("$.content[0].billableClicks").value(2))
                .andExpect(jsonPath("$.content[0].nonBillableClicks").value(1))
                .andExpect(jsonPath("$.content[0].conversionCount").value(2))
                .andExpect(jsonPath("$.content[0].pendingEarnings").value(0))
                .andExpect(jsonPath("$.content[0].validatedEarnings").value(50))
                .andExpect(jsonPath("$.content[0].refusedCommissions.length()").value(0));
        mockMvc.perform(get("/api/advertisers/me/dashboard")
                        .header(HttpHeaders.AUTHORIZATION, fixture.advertiserToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].campaignId").value(fixture.campaignId()))
                .andExpect(jsonPath("$.content[0].billableClicks").value(2))
                .andExpect(jsonPath("$.content[0].nonBillableClicks").value(1))
                .andExpect(jsonPath("$.content[0].conversionCount").value(2))
                .andExpect(jsonPath("$.content[0].validatedEarnings").value(50))
                .andExpect(jsonPath("$.content[0].totalBudget").value(1000))
                .andExpect(jsonPath("$.content[0].committedBudget").value(50));

        mockMvc.perform(get("/api/publishers/me/dashboard")
                        .header(HttpHeaders.AUTHORIZATION, fixture.advertiserToken()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/advertisers/me/dashboard")
                        .header(HttpHeaders.AUTHORIZATION, fixture.publisherToken()))
                .andExpect(status().isForbidden());

        long additionalCampaign = createCampaign(fixture.advertiserId(),
                fixture.offerId(), "Second dashboard campaign", PayoutModel.CPA_FIXED);
        participations.save(new Participation(fixture.publisherId(), additionalCampaign, UUID.randomUUID().toString()));
        mockMvc.perform(get("/api/publishers/me/dashboard").param("size", "1")
                        .header(HttpHeaders.AUTHORIZATION, fixture.publisherToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(2));
        mockMvc.perform(get("/api/advertisers/me/dashboard").param("size", "1")
                        .header(HttpHeaders.AUTHORIZATION, fixture.advertiserToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(2));

        String otherPublisherEmail = uniqueEmail();
        long otherPublisherId = registerPublisher(otherPublisherEmail);
        setProfileStatus(otherPublisherId, "ACTIVE");
        mockMvc.perform(get("/api/publishers/me/dashboard")
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(otherPublisherEmail)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
        String otherAdvertiserEmail = uniqueEmail();
        registerAndActivateAdvertiser(otherAdvertiserEmail);
        mockMvc.perform(get("/api/advertisers/me/dashboard")
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(otherAdvertiserEmail)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void dashboardsShowRefusedCommissionsWithoutCountingThemAsEarnings() throws Exception {
        DashboardFixture fixture = createDashboardFixture();
        long refusedCommission = declareSaleCommission(
                fixture.postbackToken(), fixture.billableClickIds().get(0), "DASH-REFUSED");
        mockMvc.perform(patch("/api/commissions/{id}/status", refusedCommission)
                        .header(HttpHeaders.AUTHORIZATION, fixture.advertiserToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"REFUSEE","reason":"Invalid transaction"}
                                """))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/publishers/me/dashboard")
                        .header(HttpHeaders.AUTHORIZATION, fixture.publisherToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].pendingEarnings").value(0))
                .andExpect(jsonPath("$.content[0].validatedEarnings").value(0))
                .andExpect(jsonPath("$.content[0].refusedCommissions[0].commissionId").value(refusedCommission))
                .andExpect(jsonPath("$.content[0].refusedCommissions[0].amount").value(25))
                .andExpect(jsonPath("$.content[0].refusedCommissions[0].reason").value("Invalid transaction"));
        mockMvc.perform(get("/api/advertisers/me/dashboard")
                        .header(HttpHeaders.AUTHORIZATION, fixture.advertiserToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].pendingEarnings").value(0))
                .andExpect(jsonPath("$.content[0].validatedEarnings").value(0))
                .andExpect(jsonPath("$.content[0].committedBudget").value(0))
                .andExpect(jsonPath("$.content[0].refusedCommissions[0].reason").value("Invalid transaction"));
    }

    @Test
    void postbackRateLimitCountsIdempotentReplaysAndIsScopedPerAdvertiser() throws Exception {
        String email = uniqueEmail();
        long advertiserId = registerAndActivateAdvertiser(email);
        String token = postbackBearer(email);
        UUID clickId = createPostbackClick(advertiserId, PayoutModel.CPA_FIXED, Instant.now());
        ConversionRequest request = new ConversionRequest(
                clickId, "RATE-" + UUID.randomUUID(), ConversionType.SALE, null);
        conversionService.declareConversion(advertiserId, request);
        String body = conversionJson(clickId, request.orderNumber(), "SALE");

        for (int i = 0; i < 5; i++) {
            String path = i % 2 == 0 ? POSTBACK : "/api/conversions/postback";
            mockMvc.perform(postbackAt(path, body).header(HttpHeaders.AUTHORIZATION, token))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(postbackAt("/api/conversions/postback", body)
                        .header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.retryAfterSeconds").isNumber());

        String otherEmail = uniqueEmail();
        long otherAdvertiserId = registerAndActivateAdvertiser(otherEmail);
        String otherToken = postbackBearer(otherEmail);
        UUID otherClick = createPostbackClick(otherAdvertiserId, PayoutModel.CPA_FIXED, Instant.now());
        mockMvc.perform(postbackAt("/api/v1/postbacks",
                        conversionJson(otherClick, "OTHER-" + UUID.randomUUID(), "SALE"))
                        .header(HttpHeaders.AUTHORIZATION, otherToken))
                .andExpect(status().isCreated());
    }

    @Test
    void postbackEnforcesAuthenticationRoleOwnershipAndValidation() throws Exception {
        String email = uniqueEmail();
        long advertiserId = registerAdvertiser(email);
        setProfileStatus(advertiserId, "ACTIVE");
        String bearer = postbackBearer(email);

        long otherAdvertiserId = createActiveAdvertiser();
        UUID otherClick = createPostbackClick(otherAdvertiserId, PayoutModel.CPA_FIXED, Instant.now());
        String body = conversionJson(otherClick, "OTHER-ORDER", "SALE");

        mockMvc.perform(postback(body))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401));

        assertPostbackProblem(body, bearerToken(email), 401);
        assertPostbackProblem(body, bearer, 403);
        mockMvc.perform(postback(body).with(user("2").roles("PUBLISHER")))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403));

        assertPostbackProblem(conversionJson(otherClick, " ", "SALE"), bearer, 400);
        assertPostbackProblem(conversionJson(otherClick, "BAD-TYPE", "UNKNOWN"), bearer, 400);
        var unknownClicks = meters.timer("affiliate.postbacks", "resultat", "refuse", "raison", "CLIC_INCONNU");
        long before = unknownClicks.count();
        assertPostbackProblem(conversionJson(UUID.randomUUID(), "UNKNOWN-CLICK", "SALE"), bearer, 404);
        assertThat(unknownClicks.count()).isEqualTo(before + 1);
    }

    @Test
    void postbackRejectsExpiredClicksAndIncompatiblePayoutModels() throws Exception {
        String email = uniqueEmail();
        long advertiserId = registerAdvertiser(email);
        setProfileStatus(advertiserId, "ACTIVE");
        String bearer = postbackBearer(email);

        UUID expired = createPostbackClick(advertiserId, PayoutModel.CPA_FIXED, Instant.now().minus(Duration.ofDays(31)));
        UUID cpa = createPostbackClick(advertiserId, PayoutModel.CPA_PERCENT, Instant.now());
        UUID cpl = createPostbackClick(advertiserId, PayoutModel.CPL, Instant.now());
        UUID cpc = createPostbackClick(advertiserId, PayoutModel.CPC, Instant.now());

        assertPostbackProblem(conversionJson(expired, "EXPIRED", "SALE"), bearer, 409);
        assertPostbackProblem(conversionJson(cpa, "WRONG-CPA", "REGISTRATION"), bearer, 409);
        assertPostbackProblem(conversionJson(cpl, "WRONG-CPL", "SALE"), bearer, 409);
        assertPostbackProblem(conversionJson(cpc, "WRONG-CPC", "SALE"), bearer, 409);
    }

    private UUID createPostbackClick(long advertiserId, PayoutModel payoutModel, Instant clickedAt) throws Exception {
        long offerId = createOffer(advertiserId, "Postback offer", "TECH", "postback");
        long campaignId = createCampaign(advertiserId, offerId, "Postback campaign", payoutModel);
        Participation participation = participations.save(new Participation(1L, campaignId, UUID.randomUUID().toString()));
        return clicks.save(new Click(participation, "0".repeat(64), clickedAt, true)).getId();
    }

    private long createConversionCommission(long advertiserId, String postbackToken, String orderNumber)
            throws Exception {
        UUID clickId = createPostbackClick(advertiserId, PayoutModel.CPA_FIXED, Instant.now());
        MvcResult conversion = mockMvc.perform(postback(conversionJson(clickId, orderNumber, "SALE"))
                        .header(HttpHeaders.AUTHORIZATION, postbackToken))
                .andExpect(status().isCreated())
                .andReturn();
        return jdbcTemplate.queryForObject(
                "SELECT id FROM affiliate_commissions WHERE conversion_id = ?",
                Long.class, responseId(conversion));
    }

    private long campaignIdForCommission(long commissionId) {
        return jdbcTemplate.queryForObject(
                "SELECT campaign_id FROM affiliate_commissions WHERE id = ?", Long.class, commissionId);
    }

    private String commissionStatus(long commissionId) {
        return jdbcTemplate.queryForObject(
                "SELECT status FROM affiliate_commissions WHERE id = ?", String.class, commissionId);
    }

    private BigDecimal reservedAmount(long campaignId) {
        return jdbcTemplate.queryForObject("""
                SELECT COALESCE(SUM(amount), 0) FROM affiliate_commissions
                WHERE campaign_id = ? AND status IN ('EN_ATTENTE', 'VALIDEE')
                """, BigDecimal.class, campaignId);
    }

    private int decideConcurrently(CountDownLatch ready, CountDownLatch start, long commissionId,
            String token, String body) throws Exception {
        ready.countDown();
        if (!start.await(5, TimeUnit.SECONDS)) {
            throw new IllegalStateException("Decision race did not start");
        }
        return mockMvc.perform(patch("/api/commissions/{id}/status", commissionId)
                        .header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andReturn().getResponse().getStatus();
    }

    private String postbackBearer(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/advertisers/me/postback-tokens")
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(email)))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.expiresAt").exists())
                .andReturn();
        String bearer = "Bearer " + JsonPath.read(result.getResponse().getContentAsString(), "$.token");
        mockMvc.perform(get("/api/offres").header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isUnauthorized());
        return bearer;
    }

    private String bearerToken(String email) throws Exception {
        MvcResult result = login(email, TEST_PASSWORD).andExpect(status().isOk()).andReturn();
        return "Bearer " + JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
    }

    private void assertPostbackProblem(String body, String bearer, int expectedStatus) throws Exception {
        mockMvc.perform(postback(body).header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().is(expectedStatus))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(expectedStatus));
    }

    private static MockHttpServletRequestBuilder postback(String body) {
        return post(POSTBACK).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static MockHttpServletRequestBuilder postbackAt(String path, String body) {
        return post(path).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static String conversionJson(UUID clickId, String orderNumber, String type) {
        return """
                {"clickId":"%s","orderNumber":"%s","type":"%s"}
                """.formatted(clickId, orderNumber, type);
    }

    private ResultActions login(String email, String password) throws Exception {
        String body = """
                {"email":"%s","password":"%s"}
                """.formatted(email, password);
        return mockMvc.perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private void assertLoginRejected(String email, String password) throws Exception {
        login(email, password)
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Invalid credentials"));
    }

    private void assertEncodedPassword(long profileId) {
        String hash = credentials.findById(profileId).orElseThrow().getPasswordHash();
        assertThat(hash.startsWith("{argon2id}$argon2id$")).isTrue();
        assertThat(passwordEncoder.matches(TEST_PASSWORD, hash)).isTrue();
    }

    private long createActiveAdvertiser() throws Exception {
        long advertiserId = registerAdvertiser(uniqueEmail());
        setProfileStatus(advertiserId, "ACTIVE");
        return advertiserId;
    }

    private long registerAdvertiser(String email) throws Exception {
        return responseProfileId(mockMvc.perform(post(ADVERTISER_REGISTRATION)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(advertiserJson(email)))
                .andExpect(status().isCreated())
                .andReturn());
    }

    private void setProfileStatus(long profileId, String newStatus) throws Exception {
        mockMvc.perform(patch("/api/admin/profiles/{id}/status", profileId)
                        .with(user("admin-test").roles("ADMIN")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"%s\"}".formatted(newStatus)))
                .andExpect(status().isNoContent());
    }

    private long createOffer(long advertiserId, String title, String niche, String tag) throws Exception {
        String body = """
                {"advertiserId":%d,"title":"%s","description":"E2E description","landingUrl":"https://example.com/%s","niche":"%s","tags":["%s"]}
                """.formatted(advertiserId, title, tag, niche, tag);
        return responseId(mockMvc.perform(post("/api/offres").with(user(Long.toString(advertiserId)).roles("ADVERTISER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn());
    }

    private long createCampaign(long advertiserId, long offerId, String name) throws Exception {
        return createCampaign(advertiserId, offerId, name, PayoutModel.CPC);
    }

    private long createCampaign(long advertiserId, long offerId, String name, PayoutModel payoutModel) throws Exception {
        return createCampaign(advertiserId, offerId, name, payoutModel, "1000.00", "2.50");
    }

    private long createCampaign(long advertiserId, long offerId, String name, PayoutModel payoutModel,
            String budget, String payoutValue) throws Exception {
        String body = """
                {"name":"%s","startDate":"%s","endDate":"%s","budget":%s,"payoutModel":"%s","payoutValue":%s}
                """.formatted(name, LocalDate.now().minusDays(1), LocalDate.now().plusDays(30), budget,
                payoutModel, payoutValue);
        return responseId(mockMvc.perform(post("/api/offres/{id}/campaigns", offerId)
                        .with(user(Long.toString(advertiserId)).roles("ADVERTISER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn());
    }

    private DashboardFixture createDashboardFixture() throws Exception {
        String advertiserEmail = uniqueEmail();
        long advertiserId = registerAdvertiser(advertiserEmail);
        setProfileStatus(advertiserId, "ACTIVE");
        String advertiserToken = bearerToken(advertiserEmail);
        String postbackToken = postbackBearer(advertiserEmail);
        long offerId = createOffer(advertiserId, "Dashboard offer", "TECH", "dashboard");
        long campaignId = createCampaign(advertiserId, offerId, "Dashboard campaign",
                PayoutModel.CPA_FIXED, "1000.00", "25.00");

        String publisherEmail = uniqueEmail();
        long publisherId = registerPublisher(publisherEmail);
        setProfileStatus(publisherId, "ACTIVE");
        String publisherToken = bearerToken(publisherEmail);
        Participation participation = participations.save(new Participation(
                publisherId, campaignId, UUID.randomUUID().toString()));
        List<UUID> clickIds = List.of(
                clicks.save(new Click(participation, "1".repeat(64), Instant.now(), true)).getId(),
                clicks.save(new Click(participation, "2".repeat(64), Instant.now(), true)).getId(),
                clicks.save(new Click(participation, "3".repeat(64), Instant.now(), false)).getId());
        return new DashboardFixture(advertiserId, advertiserToken, postbackToken, offerId, campaignId,
                publisherId, publisherToken, participation.getId(), clickIds);
    }

    private long declareSaleCommission(String postbackToken, UUID clickId, String orderNumber)
            throws Exception {
        MvcResult conversion = mockMvc.perform(postback(conversionJson(clickId, orderNumber, "SALE"))
                        .header(HttpHeaders.AUTHORIZATION, postbackToken))
                .andExpect(status().isCreated())
                .andReturn();
        return jdbcTemplate.queryForObject(
                "SELECT id FROM affiliate_commissions WHERE conversion_id = ?",
                Long.class, responseId(conversion));
    }

    private long registerPublisher(String email) throws Exception {
        MvcResult registration = mockMvc.perform(post(PUBLISHER_REGISTRATION)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(publisherJson(email)))
                .andExpect(status().isCreated())
                .andReturn();
        return responseProfileId(registration);
    }

    private long registerAndActivateAdvertiser(String email) throws Exception {
        long profileId = registerAdvertiser(email);
        setProfileStatus(profileId, "ACTIVE");
        return profileId;
    }

    private CampaignStatus campaignStatus(long campaignId) throws Exception {
        String response = mockMvc.perform(get("/api/campaigns").with(user("admin-test").roles("ADMIN")))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<Map<String, Object>> campaigns = JsonPath.read(response, "$[*]");
        return campaigns.stream()
                .filter(campaign -> ((Number) campaign.get("id")).longValue() == campaignId)
                .map(campaign -> CampaignStatus.valueOf((String) campaign.get("status")))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Campaign not found: " + campaignId));
    }

    private void awaitCampaignStatus(long campaignId, CampaignStatus expectedStatus) throws Exception {
        long deadline = System.nanoTime() + 5_000_000_000L;
        CampaignStatus actualStatus;
        do {
            actualStatus = campaignStatus(campaignId);
            if (actualStatus == expectedStatus) {
                return;
            }
            Thread.sleep(50);
        } while (System.nanoTime() < deadline);
        assertThat(actualStatus).isEqualTo(expectedStatus);
    }

    private void awaitParticipationInactive(String trackingCode) throws Exception {
        long deadline = System.nanoTime() + 5_000_000_000L;
        boolean active;
        do {
            active = participations.findByTrackingCode(trackingCode)
                    .map(Participation::isActive)
                    .orElse(false);
            if (!active) {
                return;
            }
            Thread.sleep(50);
        } while (System.nanoTime() < deadline);
        assertThat(active).isFalse();
    }

    private static long responseId(MvcResult result) throws Exception {
        Number id = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
        return id.longValue();
    }

    private static long responseProfileId(MvcResult result) throws Exception {
        Number id = JsonPath.read(result.getResponse().getContentAsString(), "$.profileId");
        return id.longValue();
    }

    private static String advertiserJson(String email) {
        return """
                {"profile":{"email":"%s","companyName":"E2E Company","sector":"Technology","website":"https://example.com"},
                 "password":"%s"}
                """.formatted(email, TEST_PASSWORD);
    }

    private static String publisherJson(String email) {
        return """
                {"profile":{"email":"%s","firstName":"E2E","lastName":"Publisher","niche":"TECH",
                 "bio":"Dashboard integration test","country":"MA"},"password":"%s"}
                """.formatted(email, TEST_PASSWORD);
    }

    private record DashboardFixture(long advertiserId, String advertiserToken, String postbackToken, long offerId,
            long campaignId, long publisherId, String publisherToken, long participationId, List<UUID> billableClickIds) {
    }

    private static String uniqueEmail() {
        return "e2e-" + UUID.randomUUID() + "@example.com";
    }

    private static Path writePem(String filename, String type, byte[] bytes) throws Exception {
        String encoded = Base64.getMimeEncoder(64, new byte[] {'\n'}).encodeToString(bytes);
        String pem = "-----BEGIN " + type + "-----\n" + encoded + "\n-----END " + type + "-----\n";
        return Files.writeString(jwtKeys.resolve(filename), pem);
    }
}
