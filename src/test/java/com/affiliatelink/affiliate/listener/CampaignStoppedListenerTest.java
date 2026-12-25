package com.affiliatelink.affiliate.listener;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.time.Instant;

import org.junit.jupiter.api.Test;

import com.affiliatelink.affiliate.repository.ParticipationRepository;
import com.affiliatelink.offer.CampaignStopped;

class CampaignStoppedListenerTest {
    @Test
    void deactivatesParticipationsForStoppedCampaign() {
        ParticipationRepository participations = mock(ParticipationRepository.class);
        CampaignStoppedListener listener = new CampaignStoppedListener(participations);

        listener.on(new CampaignStopped(42L, Instant.now()));

        verify(participations).deactivateByCampaignId(42L);
    }
}
