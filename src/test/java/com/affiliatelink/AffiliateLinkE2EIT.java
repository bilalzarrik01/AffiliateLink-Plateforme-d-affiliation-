package com.affiliatelink;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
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
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.affiliatelink.offer.entity.CampaignStatus;
import com.affiliatelink.profile.ProfileSuspended;
import com.affiliatelink.security.repository.CredentialsRepository;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@RecordApplicationEvents
class AffiliateLinkE2EIT {

    private static final String ADVERTISER_REGISTRATION = "/api/auth/register/advertiser";
    private static final String PUBLISHER_REGISTRATION = "/api/auth/register/publisher";
    private static final String LOGIN = "/api/auth/login";
    private static final String TEST_PASSWORD = "integration-test-only phrase";

    @Container
    static final MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.4");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ApplicationEvents applicationEvents;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @MockitoSpyBean
    private CredentialsRepository credentials;

    @DynamicPropertySource
    static void configureDataSource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", mysql::getJdbcUrl);
        registry.add("spring.datasource.username", mysql::getUsername);
        registry.add("spring.datasource.password", mysql::getPassword);
        registry.add("spring.docker.compose.enabled", () -> "false");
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
        mockMvc.perform(get("/api/advertisers/{id}", advertiserId).with(user("advertiser-test").roles("ADVERTISER")))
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
        long firstCampaignId = createCampaign(offerId, "First campaign");
        long secondCampaignId = createCampaign(offerId, "Second campaign");

        // When
        mockMvc.perform(patch("/api/campaigns/{id}/activate", firstCampaignId).with(user("advertiser-test").roles("ADVERTISER")).with(csrf()))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/campaigns/{id}/activate", secondCampaignId).with(user("advertiser-test").roles("ADVERTISER")).with(csrf()))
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
        long firstCampaignId = createCampaign(firstOfferId, "Suspension campaign one");
        long secondCampaignId = createCampaign(secondOfferId, "Suspension campaign two");
        mockMvc.perform(patch("/api/campaigns/{id}/activate", firstCampaignId).with(user("advertiser-test").roles("ADVERTISER")).with(csrf())).andExpect(status().isOk());
        mockMvc.perform(patch("/api/campaigns/{id}/activate", secondCampaignId).with(user("advertiser-test").roles("ADVERTISER")).with(csrf())).andExpect(status().isOk());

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
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/offres")).andExpect(status().isUnauthorized());

        assertThat(jdbcTemplate.queryForObject("select count(*) from profile_profiles where email = ?",
                Integer.class, email)).isZero();
    }

    @Test
    void loginReturnsProfileIdAndRoleWithoutCreatingASession() throws Exception {
        String email = uniqueEmail();
        long profileId = registerAdvertiser(email);
        setProfileStatus(profileId, "ACTIVE");

        MvcResult result = login(email, TEST_PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profileId").value(profileId))
                .andExpect(jsonPath("$.role").value("ADVERTISER"))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.token").doesNotExist())
                .andReturn();

        assertThat(result.getRequest().getSession(false)).isNull();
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
        return responseId(mockMvc.perform(post("/api/offres").with(user("advertiser-test").roles("ADVERTISER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn());
    }

    private long createCampaign(long offerId, String name) throws Exception {
        String body = """
                {"name":"%s","startDate":"%s","endDate":"%s","budget":1000.00,"payoutModel":"CPC","payoutValue":2.50}
                """.formatted(name, LocalDate.now().minusDays(1), LocalDate.now().plusDays(30));
        return responseId(mockMvc.perform(post("/api/offres/{id}/campaigns", offerId).with(user("advertiser-test").roles("ADVERTISER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn());
    }

    private CampaignStatus campaignStatus(long campaignId) throws Exception {
        String response = mockMvc.perform(get("/api/campaigns").with(user("advertiser-test").roles("ADVERTISER")))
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

    private static String uniqueEmail() {
        return "e2e-" + UUID.randomUUID() + "@example.com";
    }
}
