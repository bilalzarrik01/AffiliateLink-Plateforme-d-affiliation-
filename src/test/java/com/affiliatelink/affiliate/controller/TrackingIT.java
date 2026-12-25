package com.affiliatelink.affiliate.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import com.affiliatelink.common.BudgetEpuise;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.affiliatelink.affiliate.dto.ConversionRequest;
import com.affiliatelink.affiliate.dto.ConversionResponse;
import com.affiliatelink.affiliate.entity.Click;
import com.affiliatelink.affiliate.entity.ConversionType;
import com.affiliatelink.affiliate.service.ConversionService;
import com.affiliatelink.affiliate.service.ConversionService.Declaration;
import com.affiliatelink.affiliate.entity.Participation;
import com.affiliatelink.affiliate.repository.ClickRepository;
import com.affiliatelink.affiliate.repository.ParticipationRepository;
import com.affiliatelink.affiliate.service.TrackingService;
import com.affiliatelink.offer.entity.Campaign;
import com.affiliatelink.offer.entity.Offre;
import com.affiliatelink.offer.entity.PayoutModel;
import com.affiliatelink.offer.repository.CampaignRepository;
import com.affiliatelink.offer.repository.OffreRepository;
import com.affiliatelink.profile.Niche;

@ActiveProfiles("test")
@SpringBootTest(properties = {
        "spring.docker.compose.enabled=false",
        "app.affiliate.ip-hash-secret=test-only-ip-hash-secret-32-characters"
})
@AutoConfigureMockMvc
@RecordApplicationEvents
@Testcontainers
class TrackingIT {

    private static final String IP = "192.0.2.15";
    private static final String LANDING = "https://example.test/offer?ref=a%26b&sig=foo==&tag=1&tag=2&=value"
            + "&aff%5Fclick_id=old#details";

    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TrackingService trackingService;

    @Autowired
    private ConversionService conversionService;

    @Autowired
    private ParticipationRepository participations;

    @Autowired
    private ClickRepository clicks;

    @Autowired
    private OffreRepository offers;

    @Autowired
    private CampaignRepository campaigns;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ApplicationEvents events;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @DynamicPropertySource
    static void configureDataSource(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", postgres::getJdbcUrl);
        properties.add("spring.datasource.username", postgres::getUsername);
        properties.add("spring.datasource.password", postgres::getPassword);
    }

    @Test
    void publicLinkRedirectsWithUniqueIdAndPreservesQueryAndFragment() throws Exception {
        Participation participation = createParticipation(true, true);

        URI destination = openLink(participation);

        UUID id = readClickId(destination);
        assertThat(id.version()).isEqualTo(4);
        assertThat(destination.getRawQuery())
                .isEqualTo("ref=a%26b&sig=foo==&tag=1&tag=2&=value&aff_click_id=" + id);
        assertThat(destination.getRawFragment()).isEqualTo("details");
        Click click = clicks.findById(id).orElseThrow();
        assertThat(click.getClickedAt()).isNotNull();
        assertThat(click.isBillable()).isTrue();
        assertThat(HexFormat.of().parseHex(click.getIpHash())).hasSize(32);
        assertThat(click.getIpHash()).doesNotContain(IP);
    }

    @Test
    void unknownInactiveAndWrongMethodRequestsDoNotRecordClicks() throws Exception {
        Participation inactive = createParticipation(true, false);
        Participation inactiveCampaign = createParticipation(false, true);
        long clicksBefore = clicks.count();

        assertNotFound("unknown-tracking-code");
        assertNotFound(inactive.getTrackingCode());
        assertNotFound(inactiveCampaign.getTrackingCode());
        mockMvc.perform(post("/r/{code}", inactive.getTrackingCode())).andExpect(status().isUnauthorized());

        assertThat(clicks.count()).isEqualTo(clicksBefore);
    }

    @Test
    void repeatAfterTwoMinutesIsFreeAndAfterFifteenIsBillable() throws Exception {
        Participation participation = createParticipation(true, true);
        UUID first = readClickId(openLink(participation));
        ageBillableClick(participation, 2);
        UUID second = readClickId(openLink(participation));
        ageBillableClick(participation, 15);
        UUID third = readClickId(openLink(participation));

        assertThat(new UUID[] {first, second, third}).doesNotHaveDuplicates();
        Click initialClick = clicks.findById(first).orElseThrow();
        Click repeatedClick = clicks.findById(second).orElseThrow();
        Click laterClick = clicks.findById(third).orElseThrow();
        assertThat(initialClick.isBillable()).isTrue();
        assertThat(repeatedClick.isBillable()).isFalse();
        assertThat(laterClick.isBillable()).isTrue();
        assertThat(repeatedClick.getIpHash()).isEqualTo(initialClick.getIpHash());
        assertThat(laterClick.getIpHash()).isEqualTo(initialClick.getIpHash());
    }

    @Test
    void differentIpOrParticipationHasItsOwnBillingWindow() {
        Participation firstLink = createParticipation(true, true);
        Participation secondLink = participations.save(
                new Participation(2L, firstLink.getCampaignId(), UUID.randomUUID().toString()));

        UUID first = readClickId(trackingService.trackClick(firstLink.getTrackingCode(), IP));
        UUID otherIp = readClickId(trackingService.trackClick(firstLink.getTrackingCode(), "192.0.2.16"));
        UUID otherLink = readClickId(trackingService.trackClick(secondLink.getTrackingCode(), IP));

        assertThat(clicks.findById(first).orElseThrow().isBillable()).isTrue();
        assertThat(clicks.findById(otherIp).orElseThrow().isBillable()).isTrue();
        assertThat(clicks.findById(otherLink).orElseThrow().isBillable()).isTrue();
    }

    @Test
    void simultaneousClicksHaveExactlyOneBillableResult() throws Exception {
        Participation participation = createParticipation(true, true);
        String trackingCode = participation.getTrackingCode();
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        CompletableFuture<Void> firstSaved = new CompletableFuture<>();
        CompletableFuture<Void> allowCommit = new CompletableFuture<>();
        CountDownLatch secondStarted = new CountDownLatch(1);
        ExecutorService threads = Executors.newFixedThreadPool(2);

        try {
            Future<URI> first = threads.submit(() -> transaction.execute(status -> {
                URI destination = trackingService.trackClick(trackingCode, IP);
                firstSaved.complete(null);
                allowCommit.orTimeout(15, TimeUnit.SECONDS).join();
                return destination;
            }));
            firstSaved.get(10, TimeUnit.SECONDS);

            Future<URI> second = threads.submit(() -> {
                secondStarted.countDown();
                return trackingService.trackClick(trackingCode, IP);
            });
            assertThat(secondStarted.await(5, TimeUnit.SECONDS)).isTrue();
            assertThrows(TimeoutException.class, () -> second.get(1, TimeUnit.SECONDS));
            allowCommit.complete(null);

            UUID firstId = readClickId(first.get(10, TimeUnit.SECONDS));
            UUID secondId = readClickId(second.get(10, TimeUnit.SECONDS));
            assertThat(firstId).isNotEqualTo(secondId);
            assertThat(clicks.findById(firstId).orElseThrow().isBillable()).isTrue();
            assertThat(clicks.findById(secondId).orElseThrow().isBillable()).isFalse();
        } finally {
            allowCommit.complete(null);
            threads.shutdownNow();
        }
    }

    @Test
    void concurrentDeclarationsReturnTheSameConversion() throws Exception {
        Participation participation = createParticipation(true, true, PayoutModel.CPL);
        UUID clickId = readClickId(openLink(participation));
        ConversionRequest request = new ConversionRequest(clickId, "order-" + clickId, ConversionType.REGISTRATION, null);
        ExecutorService threads = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try {
            Callable<Declaration> declare = () -> {
                ready.countDown();
                assertThat(start.await(5, TimeUnit.SECONDS)).isTrue();
                return conversionService.declareConversion(1L, request);
            };
            Future<Declaration> first = threads.submit(declare);
            Future<Declaration> second = threads.submit(declare);
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            Declaration firstResult = first.get(10, TimeUnit.SECONDS);
            Declaration secondResult = second.get(10, TimeUnit.SECONDS);
            assertThat(firstResult.created()).isNotEqualTo(secondResult.created());
            ConversionResponse saved = firstResult.conversion();
            assertThat(secondResult.conversion()).isEqualTo(saved);
            assertThat(saved.clickId()).isEqualTo(clickId);
            assertThat(saved.orderNumber()).isEqualTo(request.orderNumber());
        } finally {
            threads.shutdownNow();
        }

        ConversionRequest conflicting = new ConversionRequest(clickId, request.orderNumber(), ConversionType.SALE, null);
        assertThatThrownBy(() -> conversionService.declareConversion(1L, conflicting))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        error -> assertThat(error.getStatusCode().value()).isEqualTo(409));
    }

    @Test
    void cpcChargesOnlyBillableClicksAndPublishesBudgetExhaustion() throws Exception {
        Participation participation = createParticipation(true, true, PayoutModel.CPC, "1000.00", "400.00");
        Long campaignId = participation.getCampaignId();
        UUID first = readClickId(openLink(participation));
        UUID repeated = readClickId(openLink(participation));
        UUID second = readClickId(trackingService.trackClick(participation.getTrackingCode(), "192.0.2.16"));
        UUID unpaid = readClickId(trackingService.trackClick(participation.getTrackingCode(), "192.0.2.17"));

        assertThat(clicks.findById(first).orElseThrow().isBillable()).isTrue();
        assertThat(clicks.findById(repeated).orElseThrow().isBillable()).isFalse();
        assertThat(clicks.findById(second).orElseThrow().isBillable()).isTrue();
        assertThat(clicks.findById(unpaid).orElseThrow().isBillable()).isFalse();
        assertThat(reserved(campaignId)).isEqualByComparingTo("800.00");
        assertThat(events.stream(BudgetEpuise.class).map(BudgetEpuise::campaignId)).contains(campaignId);
    }

    @Test
    void distinctConcurrentConversionsCompeteForTheLastCommission() throws Exception {
        Participation participation = createParticipation(true, true, PayoutModel.CPA_FIXED, "50.00", "50.00");
        UUID clickId = readClickId(openLink(participation));
        var requests = java.util.List.of(new ConversionRequest(clickId, "first-" + clickId, ConversionType.SALE, null),
                new ConversionRequest(clickId, "second-" + clickId, ConversionType.SALE, null));
        ExecutorService threads = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            var results = requests.stream().map(request -> threads.submit(() -> {
                assertThat(start.await(5, TimeUnit.SECONDS)).isTrue();
                try {
                    return conversionService.declareConversion(1L, request).created() ? 201 : 200;
                } catch (ResponseStatusException error) {
                    return error.getStatusCode().value();
                }
            })).toList();
            start.countDown();
            assertThat(java.util.List.of(results.get(0).get(10, TimeUnit.SECONDS), results.get(1).get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(201, 409);
        } finally {
            threads.shutdownNow();
        }
        assertThat(reserved(participation.getCampaignId())).isEqualByComparingTo("50.00");
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM affiliate_conversions WHERE click_id = ?
                """, Integer.class, clickId)).isEqualTo(1);
    }

    private BigDecimal reserved(Long campaignId) {
        return jdbc.queryForObject("SELECT SUM(amount) FROM affiliate_commissions WHERE campaign_id = ?",
                BigDecimal.class, campaignId);
    }

    private Participation createParticipation(boolean campaignActive, boolean participationActive) {
        return createParticipation(campaignActive, participationActive, PayoutModel.CPC);
    }

    private Participation createParticipation(boolean campaignActive, boolean participationActive, PayoutModel payoutModel) {
        return createParticipation(campaignActive, participationActive, payoutModel, "100.00", "1.00");
    }

    private Participation createParticipation(boolean campaignActive, boolean participationActive, PayoutModel payoutModel,
            String budget, String payout) {
        Offre offer = offers.save(new Offre(1L, "Tracking offer", "Test offer", LANDING, Niche.TECH));
        Campaign campaign = new Campaign("Tracking campaign", LocalDate.now(), LocalDate.now().plusDays(1),
                new BigDecimal(budget), payoutModel, new BigDecimal(payout), offer);
        campaign.activate();
        if (!campaignActive) {
            campaign.pause();
        }
        campaigns.save(campaign);
        Participation participation = new Participation(1L, campaign.getId(), UUID.randomUUID().toString());
        if (!participationActive) {
            participation.deactivate();
        }
        return participations.save(participation);
    }

    private URI openLink(Participation participation) throws Exception {
        String location = mockMvc.perform(get("/r/{code}", participation.getTrackingCode()).with(request -> {
            request.setRemoteAddr(IP);
            return request;
        }))
                .andExpect(status().isFound())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andReturn().getResponse().getHeader(HttpHeaders.LOCATION);
        return URI.create(location);
    }

    private void assertNotFound(String code) throws Exception {
        mockMvc.perform(get("/r/{code}", code))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(404));
    }

    private UUID readClickId(URI destination) {
        String prefix = "aff_click_id=";
        for (String parameter : destination.getRawQuery().split("&")) {
            if (parameter.startsWith(prefix)) {
                return UUID.fromString(parameter.substring(prefix.length()));
            }
        }
        throw new AssertionError("Missing click UUID");
    }

    private void ageBillableClick(Participation participation, int minutes) {
        int updated = jdbc.update("""
                UPDATE affiliate_clicks
                SET clicked_at = CURRENT_TIMESTAMP - make_interval(mins => ?)
                WHERE participation_id = ? AND billable = TRUE
                """, minutes, participation.getId());
        assertThat(updated).isEqualTo(1);
    }
}
