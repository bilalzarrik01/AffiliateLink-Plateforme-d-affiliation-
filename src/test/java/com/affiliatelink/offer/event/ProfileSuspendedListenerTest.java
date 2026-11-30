package com.affiliatelink.offer.event;

import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import com.affiliatelink.offer.entity.Campaign;
import com.affiliatelink.offer.entity.CampaignStatus;
import com.affiliatelink.offer.repository.CampaignRepository;
import com.affiliatelink.profile.ProfileSuspended;

class ProfileSuspendedListenerTest {

    @Test
    void shouldPauseEveryActiveCampaignForSuspendedAdvertiser() {
        // Given
        CampaignRepository campaignRepository = mock(CampaignRepository.class);
        Campaign firstCampaign = mock(Campaign.class);
        Campaign secondCampaign = mock(Campaign.class);
        ProfileSuspendedListener listener = new ProfileSuspendedListener(campaignRepository);
        when(campaignRepository.findByOffre_AdvertiserIdAndStatus(10L, CampaignStatus.ACTIVE))
                .thenReturn(List.of(firstCampaign, secondCampaign));

        // When
        listener.on(new ProfileSuspended(10L));

        // Then
        InOrder order = inOrder(campaignRepository, firstCampaign, secondCampaign);
        order.verify(campaignRepository).findByOffre_AdvertiserIdAndStatus(10L, CampaignStatus.ACTIVE);
        order.verify(firstCampaign).pause();
        order.verify(campaignRepository).save(firstCampaign);
        order.verify(secondCampaign).pause();
        order.verify(campaignRepository).save(secondCampaign);
    }
}
