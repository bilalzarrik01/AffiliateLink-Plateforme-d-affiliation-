package com.affiliatelink.affiliate.listener;

import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import com.affiliatelink.affiliate.repository.ParticipationRepository;
import com.affiliatelink.offer.CampaignStopped;

@Component
public class CampaignStoppedListener {
    private final ParticipationRepository participations;

    public CampaignStoppedListener(ParticipationRepository participations) {
        this.participations = participations;
    }

    @ApplicationModuleListener
    public void on(CampaignStopped event) {
        participations.deactivateByCampaignId(event.campaignId());
    }
}
