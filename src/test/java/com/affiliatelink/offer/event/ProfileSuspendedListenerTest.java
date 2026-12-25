package com.affiliatelink.offer.event;

import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.springframework.context.ApplicationEventPublisher;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import com.affiliatelink.offer.CampaignStopped;
import com.affiliatelink.offer.entity.Campaign;
import com.affiliatelink.offer.entity.CampaignStatus;
import com.affiliatelink.offer.repository.CampaignRepository;
import com.affiliatelink.profile.ProfileSuspended;

class ProfileSuspendedListenerTest {

    @Test
    void shouldPauseEveryActiveCampaignForSuspendedAdvertiser() {
        // Given
        CampaignRepository campaignRepository = mock(CampaignRepository.class);
        ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
        Campaign firstCampaign = mock(Campaign.class);
        Campaign secondCampaign = mock(Campaign.class);
        ProfileSuspendedListener listener = new ProfileSuspendedListener(campaignRepository, events, new SimpleMeterRegistry());
        when(campaignRepository.findByOffre_AdvertiserIdAndStatus(10L, CampaignStatus.ACTIVE))
                .thenReturn(List.of(firstCampaign, secondCampaign));
        when(firstCampaign.getId()).thenReturn(1L);
        when(secondCampaign.getId()).thenReturn(2L);

        // When
        listener.on(new ProfileSuspended(10L));

        // Then
        InOrder order = inOrder(campaignRepository, firstCampaign, secondCampaign, events);
        order.verify(campaignRepository).findByOffre_AdvertiserIdAndStatus(10L, CampaignStatus.ACTIVE);
        order.verify(firstCampaign).pause();
        order.verify(campaignRepository).save(firstCampaign);
        order.verify(events).publishEvent(org.mockito.ArgumentMatchers.isA(CampaignStopped.class));
        order.verify(secondCampaign).pause();
        order.verify(campaignRepository).save(secondCampaign);
        order.verify(events).publishEvent(org.mockito.ArgumentMatchers.isA(CampaignStopped.class));
    }
}
