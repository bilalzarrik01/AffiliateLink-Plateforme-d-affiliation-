package com.affiliatelink;

import static org.assertj.core.api.Assertions.assertThat;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.affiliatelink.offer.entity.CampaignStatus;
import com.affiliatelink.profile.ProfileSuspended;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@RecordApplicationEvents
class AffiliateLinkE2EIT {

    @Container
    static final MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.4");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ApplicationEvents applicationEvents;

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
        MvcResult registration = mockMvc.perform(post("/api/advertisers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(advertiserJson(email)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn();
        long advertiserId = responseId(registration);

        // Then
        mockMvc.perform(get("/api/advertisers/{id}", advertiserId))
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
        mockMvc.perform(post("/api/advertisers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(advertiserJson(email)))
                .andExpect(status().isCreated());

        // When / Then
        mockMvc.perform(post("/api/advertisers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(advertiserJson(email)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));

        Integer count = jdbcTemplate.queryForObject(
                "select count(*) from profile_profiles where email = ?", Integer.class, email);
        assertThat(count).isEqualTo(1);
    }

    @Test
    void activatingASecondCampaignPausesTheFirstCampaignForItsOffer() throws Exception {
        // Given
        long advertiserId = createActiveAdvertiser();
        long offerId = createOffer(advertiserId, "Successive campaign offer", "TECH", "successive");
        long firstCampaignId = createCampaign(offerId, "First campaign");
        long secondCampaignId = createCampaign(offerId, "Second campaign");

        // When
        mockMvc.perform(patch("/api/campaigns/{id}/activate", firstCampaignId))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/campaigns/{id}/activate", secondCampaignId))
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
        mockMvc.perform(get("/api/offres")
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

        mockMvc.perform(get("/api/offres")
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
        mockMvc.perform(patch("/api/campaigns/{id}/activate", firstCampaignId)).andExpect(status().isOk());
        mockMvc.perform(patch("/api/campaigns/{id}/activate", secondCampaignId)).andExpect(status().isOk());

        // When
        mockMvc.perform(patch("/api/admin/profiles/{id}/status", advertiserId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SUSPENDED\"}"))
                .andExpect(status().isNoContent());

        // Then
        assertThat(applicationEvents.stream(ProfileSuspended.class)
                .anyMatch(event -> event.profileId().equals(advertiserId))).isTrue();
        awaitCampaignStatus(firstCampaignId, CampaignStatus.PAUSED);
        awaitCampaignStatus(secondCampaignId, CampaignStatus.PAUSED);
    }

    private long createActiveAdvertiser() throws Exception {
        long advertiserId = responseId(mockMvc.perform(post("/api/advertisers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(advertiserJson(uniqueEmail())))
                .andExpect(status().isCreated())
                .andReturn());

        mockMvc.perform(patch("/api/admin/profiles/{id}/status", advertiserId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ACTIVE\"}"))
                .andExpect(status().isNoContent());
        return advertiserId;
    }

    private long createOffer(long advertiserId, String title, String niche, String tag) throws Exception {
        String body = """
                {"advertiserId":%d,"title":"%s","description":"E2E description","landingUrl":"https://example.com/%s","niche":"%s","tags":["%s"]}
                """.formatted(advertiserId, title, tag, niche, tag);
        return responseId(mockMvc.perform(post("/api/offres")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn());
    }

    private long createCampaign(long offerId, String name) throws Exception {
        String body = """
                {"name":"%s","startDate":"%s","endDate":"%s","budget":1000.00,"payoutModel":"CPC","payoutValue":2.50}
                """.formatted(name, LocalDate.now().minusDays(1), LocalDate.now().plusDays(30));
        return responseId(mockMvc.perform(post("/api/offres/{id}/campaigns", offerId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn());
    }

    private CampaignStatus campaignStatus(long campaignId) throws Exception {
        String response = mockMvc.perform(get("/api/campaigns"))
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

    private static String advertiserJson(String email) {
        return """
                {"email":"%s","companyName":"E2E Company","sector":"Technology","website":"https://example.com"}
                """.formatted(email);
    }

    private static String uniqueEmail() {
        return "e2e-" + UUID.randomUUID() + "@example.com";
    }
}
