package com.affiliatelink.affiliate.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.HexFormat;
import java.util.NoSuchElementException;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import com.affiliatelink.affiliate.entity.Participation;
import com.affiliatelink.affiliate.repository.ClickRepository;
import com.affiliatelink.affiliate.repository.ParticipationRepository;
import com.affiliatelink.offer.CampaignApi;

@ExtendWith(MockitoExtension.class)
class TrackingServiceTest {

    private static final String IP = "192.0.2.15";
    private static final String SECRET = "test-only-ip-hash-secret-32-characters";
    private static final String CODE = "test-tracking-code";

    @Mock
    private ParticipationRepository participations;

    @Mock
    private ClickRepository clicks;

    @Mock
    private CampaignApi campaigns;

    @Mock
    private CommissionService commissions;

    private TrackingService service;

    @BeforeEach
    void setUp() {
        service = new TrackingService(participations, clicks, campaigns, new IpHasher(SECRET), commissions);
    }

    @Test
    void unknownLinkDoesNotRecordAClick() {
        when(participations.findByTrackingCodeForUpdate(CODE)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.trackClick(CODE, IP)).isInstanceOf(NoSuchElementException.class);
        verifyNoInteractions(clicks, campaigns);
    }

    @ParameterizedTest
    @ValueSource(strings = {"javascript:alert(1)", "https://example.test/a b", "//example.test/offer"})
    void invalidDestinationDoesNotRecordAClick(String landingUrl) {
        when(participations.findByTrackingCodeForUpdate(CODE))
                .thenReturn(Optional.of(new Participation(1L, 2L, CODE)));
        when(campaigns.findActiveCampaignLandingUrl(2L)).thenReturn(Optional.of(landingUrl));

        assertThatThrownBy(() -> service.trackClick(CODE, IP)).isInstanceOf(NoSuchElementException.class);
        verifyNoInteractions(clicks);
    }

    @Test
    void hashIsStableAndChangesWithTheSecret() {
        String hash = new IpHasher(SECRET).hash(IP);

        assertThat(HexFormat.of().parseHex(hash)).hasSize(32);
        assertThat(hash).isEqualTo(new IpHasher(SECRET).hash(IP)).doesNotContain(IP);
        assertThat(hash).isNotEqualTo(new IpHasher(SECRET + "-different").hash(IP));
    }

    @Test
    void missingSecretPreventsRecordingAClick() {
        TrackingService unconfiguredService = new TrackingService(participations, clicks, campaigns, new IpHasher(""), commissions);
        when(participations.findByTrackingCodeForUpdate(CODE))
                .thenReturn(Optional.of(new Participation(1L, 2L, CODE)));
        when(campaigns.findActiveCampaignLandingUrl(2L)).thenReturn(Optional.of("https://example.test/offer"));

        assertThatThrownBy(() -> unconfiguredService.trackClick(CODE, IP))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        exception -> assertThat(exception.getStatusCode().value()).isEqualTo(503));
        verifyNoInteractions(clicks);
    }
}
