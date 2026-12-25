package com.affiliatelink.offer.listener;

import static org.mockito.ArgumentMatchers.isA;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.context.ApplicationEventPublisher;

import com.affiliatelink.common.BudgetEpuise;
import com.affiliatelink.offer.CampaignStopped;
import com.affiliatelink.offer.entity.Campaign;
import com.affiliatelink.offer.entity.CampaignStatus;
import com.affiliatelink.offer.repository.CampaignRepository;

class BudgetEpuiseListenerTest {
    @Test
    void pausesActiveCampaignAndPublishesCampaignStopped() {
        CampaignRepository campaigns = mock(CampaignRepository.class);
        ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
        Campaign campaign = mock(Campaign.class);
        BudgetEpuiseListener listener = new BudgetEpuiseListener(campaigns, events, new SimpleMeterRegistry());
        when(campaigns.findByIdForUpdate(10L)).thenReturn(Optional.of(campaign));
        when(campaign.getStatus()).thenReturn(CampaignStatus.ACTIVE);
        when(campaign.getId()).thenReturn(10L);

        listener.on(new BudgetEpuise(10L));

        InOrder order = inOrder(campaigns, campaign, events);
        order.verify(campaigns).findByIdForUpdate(10L);
        order.verify(campaign).pause();
        order.verify(campaigns).save(campaign);
        order.verify(events).publishEvent(isA(CampaignStopped.class));
    }

    @Test
    void doesNotRepublishForAlreadyStoppedCampaign() {
        CampaignRepository campaigns = mock(CampaignRepository.class);
        ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
        Campaign campaign = mock(Campaign.class);
        BudgetEpuiseListener listener = new BudgetEpuiseListener(campaigns, events, new SimpleMeterRegistry());
        when(campaigns.findByIdForUpdate(10L)).thenReturn(Optional.of(campaign));
        when(campaign.getStatus()).thenReturn(CampaignStatus.PAUSED);

        listener.on(new BudgetEpuise(10L));

        verify(campaign, never()).pause();
        verify(campaigns, never()).save(campaign);
        verify(events, never()).publishEvent(isA(CampaignStopped.class));
    }
}
